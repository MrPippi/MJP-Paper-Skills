#!/usr/bin/env node
/**
 * Skill evaluation, step 2: grades the plugins scripts/eval-generate.mjs collected.
 *
 *   node scripts/eval-score.mjs <run dir> [--accept-eula]
 *
 * 1. Builds every unit and each task's probe with verify/eval/eval.gradle (the pinned dev bundle of each task's Minecraft version).
 * 2. Runs the task's static checks over the generated files.
 * 3. With --accept-eula, runs each unit that compiled on a real Paper (or Folia) server next to the task's
 *    probe, like scripts/runtime-check.mjs. Writing eula=true accepts the Minecraft EULA
 *    (https://aka.ms/MinecraftEULA); without the flag the runtime step is skipped and nothing can pass.
 *
 * Writes <run>/results.json and <run>/summary.md, and prints the summary. Set JAVA or JAVA_HOME to a JDK 25.
 */
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { loadTasks, skillUsage, staticResults, summarize } from './lib/eval.mjs';
import { downloadPaper, newServerDir, pinnedBundle, preparePaper, runServer, serverBuildFor } from './lib/paper-server.mjs';
import { evaluateStart, START_TIMEOUT_MS } from './lib/probe-log.mjs';
import { REPO_ROOT } from './lib/registry.mjs';

function javaCommand() {
  if (process.env.JAVA) return process.env.JAVA;
  if (process.env.JAVA_HOME) return path.join(process.env.JAVA_HOME, 'bin', 'java');
  return 'java';
}

/** Every generated unit in the run: { task, condition, repeat, dir, meta }. */
function units(runDir, tasks) {
  const found = [];
  for (const task of tasks) {
    const taskDir = path.join(runDir, task.id);
    if (!fs.existsSync(taskDir)) continue;
    for (const name of fs.readdirSync(taskDir).sort()) {
      const metaFile = path.join(taskDir, name, 'meta.json');
      if (!fs.existsSync(metaFile)) continue;
      const meta = JSON.parse(fs.readFileSync(metaFile, 'utf8'));
      found.push({ task, condition: meta.condition, repeat: meta.repeat, dir: path.join(taskDir, name), name, meta });
    }
  }
  return found;
}

function listFiles(dir) {
  if (!fs.existsSync(dir)) return [];
  return fs.readdirSync(dir, { recursive: true, withFileTypes: true })
    .filter((e) => e.isFile())
    .map((e) => path.join(e.parentPath ?? e.path, e.name));
}

/** From the transcript rather than meta.json, so an old run can be graded again with the current rules. */
function readUsage(unitDir) {
  const transcript = path.join(unitDir, 'transcript.jsonl');
  return fs.existsSync(transcript) ? skillUsage(fs.readFileSync(transcript, 'utf8').split(/\r?\n/)) : null;
}

/** Builds the jars of every task for `mc`; returns the Gradle output (compile errors name the unit's folder). */
function build(runDir, mc) {
  const args = ['buildEvalPlugins', `-Pmc=${mc}`, `-PevalRun=${runDir}`, '--continue', '--console=plain'];
  const options = { cwd: path.join(REPO_ROOT, 'verify'), encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 };
  // gradlew.bat needs a shell on Windows: pass one quoted command line instead of separate arguments
  const quote = (arg) => (/[\s"&|<>^]/.test(arg) ? `"${arg.replace(/"/g, '""')}"` : arg);
  const result = process.platform === 'win32'
    ? spawnSync([path.join(REPO_ROOT, 'verify', 'gradlew.bat'), ...args].map(quote).join(' '), { ...options, shell: true })
    : spawnSync(path.join(REPO_ROOT, 'verify', 'gradlew'), args, options);
  const output = `${result.stdout}\n${result.stderr}`;
  fs.writeFileSync(path.join(runDir, `gradle-${mc}.log`), output);
  return output;
}

function compileErrors(gradleOutput, unitDir) {
  const marker = path.normalize(unitDir);
  return gradleOutput.split(/\r?\n/).filter((line) => path.normalize(line).includes(marker) && /error:/.test(line)).map((l) => l.trim());
}

async function prepareServer(mc, project, java) {
  const root = path.join(REPO_ROOT, 'verify', 'build', 'runtime', mc);
  const prefix = project === 'paper' ? '' : `${project}-`;
  const download = await downloadPaper(serverBuildFor(mc, pinnedBundle(mc), project), path.join(root, `${prefix}downloads`));
  const baseDir = path.join(root, `${prefix}base`);
  preparePaper(download.jar, baseDir, java);
  return { jar: download.jar, baseDir };
}

async function runtime(unit, jars, server, java) {
  const dir = path.join(unit.dir, 'server');
  newServerDir(server.baseDir, server.jar, dir, jars);
  const checks = [];
  const errors = [];
  const probeLog = [];
  for (let start = 1; start <= unit.task.starts; start++) {
    const result = evaluateStart(await runServer(dir, java, path.join(unit.dir, `start-${start}.log`), START_TIMEOUT_MS));
    checks.push(...result.checks);
    probeLog.push(...result.probeLog.map((line) => `start ${start}: ${line}`));
    errors.push(...result.errors.map((e) => `start ${start}: ${e}`));
    if (!result.finished) break;
  }
  fs.rmSync(dir, { recursive: true, force: true });   // worlds are large; the logs stay
  return { passed: checks.filter((c) => c.ok).length, expected: unit.task.checks, failed: checks.filter((c) => !c.ok).map((c) => c.what), errors, probeLog };
}

async function main() {
  const args = process.argv.slice(2);
  const runDir = path.resolve(args.find((a) => !a.startsWith('--')) ?? '');
  if (!fs.existsSync(runDir)) throw new Error('Usage: node scripts/eval-score.mjs <run dir> [--accept-eula]');
  const acceptEula = args.includes('--accept-eula');
  const tasks = loadTasks();
  const all = units(runDir, tasks);
  if (!all.length) throw new Error(`No generated units in ${runDir}`);

  console.log(`building ${all.length} unit(s) ...`);
  const gradleOutput = [...new Set(all.map((u) => u.task.mc))].map((mc) => build(runDir, mc)).join('\n');
  const jarsDir = path.join(runDir, 'jars');
  const java = javaCommand();
  const servers = {};
  const results = [];
  for (const unit of all) {
    const jar = path.join(jarsDir, `${unit.task.id}-${unit.name}.jar`);
    const probe = path.join(jarsDir, `probe-${unit.task.id}.jar`);
    const srcDir = path.join(unit.dir, 'src');
    const files = listFiles(srcDir).map((f) => ({ path: path.relative(unit.dir, f).replace(/\\/g, '/'), text: fs.readFileSync(f, 'utf8') }));
    const compiled = fs.existsSync(jar);
    let runtimeResult = null;
    if (compiled && acceptEula) {
      if (!fs.existsSync(probe)) throw new Error(`${probe} is missing: see the gradle logs in ${runDir}`);
      const server = `${unit.task.server} ${unit.task.mc}`;
      servers[server] ??= await prepareServer(unit.task.mc, unit.task.server, java);
      console.log(`running ${unit.task.id} ${unit.name} on ${server} ...`);
      runtimeResult = await runtime(unit, [jar, probe], servers[server], java);
    }
    results.push({
      task: unit.task.id,
      condition: unit.condition,
      repeat: unit.repeat,
      skill: unit.task.skill,
      generationError: unit.meta.error,
      usage: readUsage(unit.dir),
      files: files.map((f) => f.path),
      compiled,
      compileErrors: compiled ? [] : compileErrors(gradleOutput, unit.dir),
      static: staticResults(unit.task, files),
      runtime: runtimeResult,
    });
  }

  const summary = summarize(results);
  fs.writeFileSync(path.join(runDir, 'results.json'), JSON.stringify(results, null, 2) + '\n');
  fs.writeFileSync(path.join(runDir, 'summary.md'), summary + '\n');
  console.log(summary);
  if (!acceptEula) console.log('\nRuntime checks skipped: pass --accept-eula to run them (accepts the Minecraft EULA).');
  if (process.env.GITHUB_STEP_SUMMARY) fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, `### Skill evaluation\n\n${summary}\n`);
}

main().catch((error) => {
  console.error(error.message);
  process.exit(1);
});
