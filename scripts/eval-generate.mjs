#!/usr/bin/env node
/**
 * Skill evaluation, step 1: has an AI coding agent write each eval task twice, with and without the skills.
 *
 *   node scripts/eval-generate.mjs [--tasks a,b] [--conditions skills,none] [--repeat 1] [--model sonnet] [--out DIR]
 *
 * Each run gets a fresh workspace outside the repository (the OS temp folder): the task's build.gradle from
 * eval/workspace/, and for the `skills` condition every skill copied to .claude/skills/<id>/, the layout
 * `npx skills add` produces. The agent is Claude Code in headless mode (`claude -p`) with only file tools and
 * the Skill tool, and with user settings, hooks, plugins and MCP servers left out (--setting-sources project,
 * --strict-mcp-config), so both conditions differ only in the skills folder.
 *
 * Output (default verify/build/eval/<timestamp>/): <task>/<condition>-<n>/src/ (what the agent wrote),
 * transcript.jsonl and meta.json. Grade it with scripts/eval-score.mjs. Uses the Claude account that
 * `claude` is logged in to (or CLAUDE_CODE_OAUTH_TOKEN / ANTHROPIC_API_KEY).
 */
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { CONDITIONS, EVAL_DIR, loadTasks, skillUsage } from './lib/eval.mjs';
import { pinnedBundle, pinnedJava } from './lib/paper-server.mjs';
import { REPO_ROOT, platformOf, readRegistry } from './lib/registry.mjs';

const RUN_TIMEOUT_MS = 20 * 60 * 1000;
const TOOLS = 'Read,Write,Edit,Glob,Grep,Skill';

const preamble = (mc) => `You are working in a Paper plugin project for Minecraft ${mc} (Java ${pinnedJava(mc)}, Gradle; see build.gradle).
Write the complete plugin: Java sources under src/main/java, and the plugin descriptor plus any other resources under src/main/resources.
The plugin must be named \`EvalPlugin\` and its main class must be \`com.example.eval.EvalPlugin\`.
You cannot run commands or builds, so write code that compiles as it is. Do not change build.gradle or settings.gradle.

Task: `;

function parseArgs(argv) {
  const value = (name, fallback) => {
    const i = argv.indexOf(`--${name}`);
    return i >= 0 && argv[i + 1] ? argv[i + 1] : fallback;
  };
  const list = (name, fallback) => value(name, fallback).split(',').map((s) => s.trim()).filter(Boolean);
  const conditions = list('conditions', CONDITIONS.join(','));
  const bad = conditions.filter((c) => !CONDITIONS.includes(c));
  if (bad.length) throw new Error(`Unknown condition(s): ${bad.join(', ')} (expected ${CONDITIONS.join(', ')})`);
  const repeat = Number(value('repeat', '1'));
  if (!Number.isInteger(repeat) || repeat < 1) throw new Error('--repeat must be a positive integer');
  const stamp = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
  return {
    tasks: list('tasks', ''),
    conditions,
    repeat,
    model: value('model', 'sonnet'),
    out: path.resolve(value('out', path.join(REPO_ROOT, 'verify', 'build', 'eval', stamp))),
  };
}

/** Copies every skill to .claude/skills/<id>/, the flat layout `npx skills add` installs. */
function installSkills(workspace) {
  const registry = readRegistry();
  for (const skill of registry.skills) {
    const from = path.join(REPO_ROOT, '.claude', 'skills', platformOf(registry, skill).skillsDir, skill.id);
    fs.cpSync(from, path.join(workspace, '.claude', 'skills', skill.id), { recursive: true });
  }
}

function prepareWorkspace(task, condition, name) {
  const workspace = fs.mkdtempSync(path.join(os.tmpdir(), `mjp-eval-${name}-`));
  fs.cpSync(path.join(EVAL_DIR, 'workspace', task.build), workspace, { recursive: true });
  const buildFile = path.join(workspace, 'build.gradle');
  const build = fs.readFileSync(buildFile, 'utf8').replaceAll('@BUNDLE@', pinnedBundle(task.mc)).replaceAll('@JAVA@', pinnedJava(task.mc));
  fs.writeFileSync(buildFile, build);
  fs.mkdirSync(path.join(workspace, 'src', 'main', 'java'), { recursive: true });
  fs.mkdirSync(path.join(workspace, 'src', 'main', 'resources'), { recursive: true });
  if (condition === 'skills') installSkills(workspace);
  return workspace;
}

/** Runs `claude -p` in the workspace; resolves with the transcript lines. */
function runAgent(workspace, prompt, model, transcriptFile) {
  const args = [
    '-p', prompt,
    '--model', model,
    '--tools', TOOLS,
    '--permission-mode', 'acceptEdits',
    '--setting-sources', 'project',
    '--strict-mcp-config',
    '--no-session-persistence',
    '--output-format', 'stream-json',
    '--verbose',
  ];
  return new Promise((resolve, reject) => {
    const child = spawn('claude', args, { cwd: workspace, stdio: ['ignore', 'pipe', 'pipe'] });
    const out = fs.createWriteStream(transcriptFile);
    let text = '';
    let stderr = '';
    child.stdout.on('data', (chunk) => {
      text += chunk.toString('utf8');
      out.write(chunk);
    });
    child.stderr.on('data', (chunk) => {
      stderr += chunk.toString('utf8');
    });
    const timer = setTimeout(() => child.kill('SIGKILL'), RUN_TIMEOUT_MS);
    child.on('error', (error) => {
      clearTimeout(timer);
      out.end();
      reject(new Error(`could not start claude: ${error.message}`));
    });
    child.on('close', (code) => {
      clearTimeout(timer);
      out.end(() => {
        if (code !== 0 && !text.includes('"type":"result"')) reject(new Error(`claude exited with code ${code}: ${stderr.trim().slice(0, 500)}`));
        else resolve(text.split(/\r?\n/));
      });
    });
  });
}

async function main() {
  const options = parseArgs(process.argv.slice(2));
  const tasks = loadTasks(options.tasks);
  fs.mkdirSync(options.out, { recursive: true });
  console.log(`writing to ${options.out}`);
  let failures = 0;
  for (const task of tasks) {
    for (let n = 1; n <= options.repeat; n++) {
      for (const condition of options.conditions) {
        const name = `${task.id}-${condition}-${n}`;
        const dir = path.join(options.out, task.id, `${condition}-${n}`);
        fs.rmSync(dir, { recursive: true, force: true });
        fs.mkdirSync(dir, { recursive: true });
        const workspace = prepareWorkspace(task, condition, name);
        const started = Date.now();
        let usage = null;
        let error = null;
        try {
          const lines = await runAgent(workspace, preamble(task.mc) + task.prompt, options.model, path.join(dir, 'transcript.jsonl'));
          usage = skillUsage(lines);
          fs.cpSync(path.join(workspace, 'src'), path.join(dir, 'src'), { recursive: true });
        } catch (e) {
          error = e.message;
          failures += 1;
        } finally {
          fs.rmSync(workspace, { recursive: true, force: true });
        }
        const meta = { task: task.id, condition, repeat: n, model: options.model, skill: task.skill, usage, error, seconds: Math.round((Date.now() - started) / 1000) };
        fs.writeFileSync(path.join(dir, 'meta.json'), JSON.stringify(meta, null, 2) + '\n');
        const used = usage?.skills?.length ? ` skills=${usage.skills.join('+')}` : '';
        console.log(`${error ? 'ERROR' : 'done '} ${name} (${meta.seconds} s${used})${error ? `: ${error}` : ''}`);
      }
    }
  }
  if (failures) process.exit(1);
}

main().catch((error) => {
  console.error(error.message);
  process.exit(1);
});
