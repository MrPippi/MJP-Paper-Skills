/**
 * Shared helpers for the skill evaluation (eval/, scripts/eval-generate.mjs, scripts/eval-score.mjs).
 *
 * A task (eval/tasks/<id>/task.json) is one plugin request given to an AI coding agent twice:
 * once with the skills installed and once without. The generated plugin is graded by
 *   - compiling it against the pinned Paper dev bundle (verify/eval.gradle),
 *   - static checks: regular expressions over the Java sources or the plugin descriptor,
 *   - runtime checks: a probe plugin (eval/tasks/<id>/probe/) on a real Paper or Folia server.
 *
 * These helpers are pure (no network, no child processes) and are unit-tested in web/tests/eval.test.ts.
 */
import fs from 'node:fs';
import path from 'node:path';
import { REPO_ROOT, allTargets, readRegistry } from './registry.mjs';

export const EVAL_DIR = path.join(REPO_ROOT, 'eval');
export const TASKS_DIR = path.join(EVAL_DIR, 'tasks');
export const CONDITIONS = ['skills', 'none'];
export const BUILDS = ['paper-api', 'paperweight'];
const SERVERS = ['paper', 'folia'];
/** Minecraft version of a task without `mc`. */
const DEFAULT_MC = '26.3';
const CHECK_SCOPES = ['java', 'descriptor', 'any'];
const DESCRIPTOR = /(^|\/)(paper-)?plugin\.yml$/;

/** Every task under eval/tasks, sorted by id; `only` limits it to those ids (unknown ids throw). */
export function loadTasks(only = []) {
  const ids = fs.readdirSync(TASKS_DIR).filter((d) => fs.existsSync(path.join(TASKS_DIR, d, 'task.json'))).sort();
  const unknown = only.filter((id) => !ids.includes(id));
  if (unknown.length) throw new Error(`Unknown eval task(s): ${unknown.join(', ')}`);
  return ids
    .filter((id) => only.length === 0 || only.includes(id))
    .map((id) => ({ mc: DEFAULT_MC, static: [], support: [], ...JSON.parse(fs.readFileSync(path.join(TASKS_DIR, id, 'task.json'), 'utf8')) }));
}

/** Problems with a task definition (empty when valid). */
export function validateTask(task) {
  const problems = [];
  const registry = readRegistry();
  const skills = registry.skills.map((s) => s.id);
  if (!allTargets(registry).includes(task.mc ?? DEFAULT_MC)) problems.push(`mc must be one of ${allTargets(registry).join(', ')}`);
  if (!/^[a-z0-9-]+$/.test(task.id ?? '')) problems.push('id must be kebab-case');
  if (!skills.includes(task.skill)) problems.push(`skill "${task.skill}" is not in the registry`);
  if (!BUILDS.includes(task.build)) problems.push(`build must be one of ${BUILDS.join(', ')}`);
  if (!SERVERS.includes(task.server)) problems.push(`server must be one of ${SERVERS.join(', ')}`);
  if (!Number.isInteger(task.starts) || task.starts < 1) problems.push('starts must be a positive integer');
  if (!Number.isInteger(task.checks) || task.checks < 1) problems.push('checks must be a positive integer');
  if (typeof task.prompt !== 'string' || task.prompt.trim() === '') problems.push('prompt must be a non-empty string');
  for (const check of task.static ?? []) {
    if (!check.id || !check.what) problems.push('every static check needs an id and a what');
    if (!CHECK_SCOPES.includes(check.in)) problems.push(`static check ${check.id}: in must be one of ${CHECK_SCOPES.join(', ')}`);
    if (Boolean(check.require) === Boolean(check.forbid)) problems.push(`static check ${check.id}: needs exactly one of require or forbid`);
  }
  if (task.id && fs.existsSync(TASKS_DIR) && !fs.existsSync(path.join(TASKS_DIR, task.id, 'probe', 'resources', 'plugin.yml'))) {
    problems.push(`eval/tasks/${task.id}/probe/resources/plugin.yml is missing`);
  }
  return problems;
}

function inScope(file, scope) {
  if (scope === 'java') return file.path.endsWith('.java');
  if (scope === 'descriptor') return DESCRIPTOR.test(file.path.replace(/\\/g, '/'));
  return true;
}

/**
 * Runs a task's static checks over the generated files.
 * @param {{ static?: { id: string, what: string, in: string, require?: string, forbid?: string }[] }} task
 * @param {{ path: string, text: string }[]} files
 * @returns {{ id: string, what: string, ok: boolean }[]}
 */
export function staticResults(task, files) {
  return (task.static ?? []).map((check) => {
    const pattern = new RegExp(check.require ?? check.forbid, 'm');
    const found = files.filter((f) => inScope(f, check.in)).some((f) => pattern.test(f.text));
    return { id: check.id, what: check.what, ok: check.require ? found : !found };
  });
}

const SKILL_FILE = /[\\/]\.claude[\\/]skills[\\/]([^\\/]+)[\\/](SKILL\.md|template\.md|examples\.md|references[\\/])/;

/** What the agent did (`skills`: invoked with the Skill tool or opened directly), from a `claude -p --output-format stream-json` transcript (one JSON object per line). */
export function skillUsage(lines) {
  const skills = [];
  let skillFilesRead = 0;
  let result = {};
  for (const line of lines) {
    let event;
    try {
      event = JSON.parse(line);
    } catch {
      continue;
    }
    if (event.type === 'result') result = event;
    if (event.type !== 'assistant') continue;
    for (const part of event.message?.content ?? []) {
      if (part.type !== 'tool_use') continue;
      if (part.name === 'Skill' && part.input?.skill && !skills.includes(part.input.skill)) skills.push(part.input.skill);
      const opened = part.name === 'Read' ? (part.input?.file_path ?? '').match(SKILL_FILE) : null;
      if (opened) {
        skillFilesRead += 1;
        if (!skills.includes(opened[1])) skills.push(opened[1]);   // read directly, without the Skill tool
      }
    }
  }
  return {
    skills,
    skillFilesRead,
    costUsd: result.total_cost_usd ?? null,
    turns: result.num_turns ?? null,
    durationMs: result.duration_ms ?? null,
    error: Boolean(result.is_error),
  };
}

/** 'pass' | 'fail' | 'no-compile' for one graded run. */
export function outcome(result) {
  if (!result.compiled) return 'no-compile';
  const staticOk = result.static.every((c) => c.ok);
  const runtime = result.runtime;
  const runtimeOk = runtime !== null && runtime.errors.length === 0 && runtime.passed === runtime.expected;
  return staticOk && runtimeOk ? 'pass' : 'fail';
}

const yesNo = (value) => (value ? 'yes' : 'no');

/** Runs of one condition that passed, as `passed/total` (`–` when there are none). */
function rate(runs) {
  return runs.length ? `${runs.filter((r) => outcome(r) === 'pass').length}/${runs.length}` : '–';
}

/** Markdown report: pass rate per condition and per task, then one row per run. */
export function summarize(results) {
  const lines = ['| Condition | Passed |', '|---|---|'];
  for (const condition of CONDITIONS) {
    const runs = results.filter((r) => r.condition === condition);
    if (runs.length) lines.push(`| ${condition} | ${rate(runs)} |`);
  }
  lines.push('', '| Task | skills | none | Used the expected skill |', '|---|---|---|---|');
  for (const task of new Set(results.map((r) => r.task))) {
    const of = (condition) => results.filter((r) => r.task === task && r.condition === condition);
    const used = of('skills').filter((r) => r.usage?.skills?.includes(r.skill)).length;
    lines.push(`| ${task} | ${rate(of('skills'))} | ${rate(of('none'))} | ${used}/${of('skills').length} |`);
  }
  lines.push('', '| Task | Condition | Run | Compiles | Static | Runtime | Result | Skills used |', '|---|---|---|---|---|---|---|---|');
  for (const r of results) {
    const staticText = r.static.length ? `${r.static.filter((c) => c.ok).length}/${r.static.length}` : '–';
    const runtimeText = r.runtime ? `${r.runtime.passed}/${r.runtime.expected}` : '–';
    const used = r.usage?.skills?.length ? r.usage.skills.map((s) => `\`${s}\``).join(', ') : '–';
    lines.push(`| ${r.task} | ${r.condition} | ${r.repeat} | ${yesNo(r.compiled)} | ${staticText} | ${runtimeText} | ${outcome(r)} | ${used} |`);
  }
  return lines.join('\n');
}
