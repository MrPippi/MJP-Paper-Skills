/**
 * The skill evaluation (eval/, scripts/eval-*.mjs): task definitions are valid, and the pure
 * scoring helpers in scripts/lib/eval.mjs grade generated code and summarise runs correctly.
 */
import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import { loadTasks, validateTask, staticResults, skillUsage, outcome, summarize } from '../../scripts/lib/eval.mjs';

const task = {
  id: 'demo',
  skill: 'paper-custom-recipes',
  build: 'paper-api',
  server: 'paper',
  starts: 1,
  checks: 2,
  prompt: 'Add a recipe.',
  static: [
    { id: 'no-versioned-craftbukkit', what: 'no versioned CraftBukkit package', in: 'java', forbid: 'org\\.bukkit\\.craftbukkit\\.v\\d' },
    { id: 'folia-flag', what: 'descriptor declares folia-supported', in: 'descriptor', require: 'folia-supported:\\s*true' },
  ],
};

describe('eval tasks', () => {
  it('every task in eval/tasks is valid and names a registry skill', () => {
    const tasks = loadTasks();
    assert.ok(tasks.length >= 6, `expected at least 6 tasks, got ${tasks.length}`);
    for (const t of tasks) assert.deepEqual(validateTask(t), [], t.id);
  });

  it('rejects a task with an unknown build, a missing prompt or a check with both require and forbid', () => {
    const bad = { ...task, mc: '1.8.8', build: 'maven', prompt: '', static: [{ id: 'x', what: 'x', in: 'java', require: 'a', forbid: 'b' }] };
    const problems = validateTask(bad).join('\n');
    assert.match(problems, /build/);
    assert.match(problems, /prompt/);
    assert.match(problems, /mc must be one of 26\.3, 1\.21\.11/);
    assert.match(problems, /exactly one of require or forbid/);
  });
});

describe('staticResults', () => {
  const files = [
    { path: 'src/main/java/com/example/eval/EvalPlugin.java', text: 'import org.bukkit.craftbukkit.v1_21_R3.entity.CraftPlayer;' },
    { path: 'src/main/resources/plugin.yml', text: 'name: EvalPlugin\nmain: com.example.eval.EvalPlugin\n' },
  ];

  it('fails a forbidden pattern found in Java and a required pattern missing from the descriptor', () => {
    const results = staticResults(task, files);
    assert.deepEqual(results.map((r) => [r.id, r.ok]), [['no-versioned-craftbukkit', false], ['folia-flag', false]]);
  });

  it('passes when the Java is clean and paper-plugin.yml declares the flag', () => {
    const fixed = [
      { path: 'src/main/java/com/example/eval/EvalPlugin.java', text: 'import org.bukkit.craftbukkit.entity.CraftPlayer;' },
      { path: 'src/main/resources/paper-plugin.yml', text: 'folia-supported: true\n' },
    ];
    assert.ok(staticResults(task, fixed).every((r) => r.ok));
  });

  it('does not look for descriptor patterns in Java files', () => {
    const javaOnly = [{ path: 'src/main/java/A.java', text: '// folia-supported: true' }];
    assert.equal(staticResults(task, javaOnly).find((r) => r.id === 'folia-flag')?.ok, false);
  });
});

describe('skillUsage', () => {
  it('counts Skill invocations and reads of SKILL.md / template.md / references from a stream-json transcript', () => {
    const lines = [
      JSON.stringify({ type: 'assistant', message: { content: [{ type: 'tool_use', name: 'Skill', input: { skill: 'paper-custom-recipes' } }] } }),
      JSON.stringify({ type: 'assistant', message: { content: [{ type: 'tool_use', name: 'Read', input: { file_path: '/w/.claude/skills/paper-custom-recipes/references/paper-api-platform.md' } }] } }),
      JSON.stringify({ type: 'assistant', message: { content: [{ type: 'tool_use', name: 'Read', input: { file_path: '/w/src/Main.java' } }] } }),
      'not json',
      JSON.stringify({ type: 'result', total_cost_usd: 0.42, num_turns: 7, duration_ms: 61000, is_error: false }),
    ];
    assert.deepEqual(skillUsage(lines), {
      skills: ['paper-custom-recipes'],
      skillFilesRead: 1,
      costUsd: 0.42,
      turns: 7,
      durationMs: 61000,
      error: false,
    });
  });
});

describe('skillUsage without the Skill tool', () => {
  it('counts a skill whose files the agent opened directly, once, also with Windows paths', () => {
    const read = (file_path: string) => JSON.stringify({ type: 'assistant', message: { content: [{ type: 'tool_use', name: 'Read', input: { file_path } }] } });
    const usage = skillUsage([
      read('C:\\w\\.claude\\skills\\paper-registry-events\\SKILL.md'),
      read('/w/.claude/skills/paper-registry-events/examples.md'),
      read('/w/build.gradle'),
    ]);
    assert.deepEqual(usage.skills, ['paper-registry-events']);
    assert.equal(usage.skillFilesRead, 2);
  });
});

describe('outcome and summarize', () => {
  const pass = { compiled: true, static: [{ ok: true }], runtime: { passed: 2, expected: 2, errors: [] } };
  const runtimeFail = { compiled: true, static: [{ ok: true }], runtime: { passed: 1, expected: 2, errors: [] } };
  const noCompile = { compiled: false, static: [{ ok: true }], runtime: null };

  it('passes only when it compiles, every static check passes and every runtime check passes without errors', () => {
    assert.equal(outcome(pass), 'pass');
    assert.equal(outcome(runtimeFail), 'fail');
    assert.equal(outcome(noCompile), 'no-compile');
    assert.equal(outcome({ ...pass, runtime: { passed: 2, expected: 2, errors: ['boom'] } }), 'fail');
    assert.equal(outcome({ ...pass, static: [{ ok: false }] }), 'fail');
  });

  it('summarises pass rates per condition and lists every result', () => {
    const md = summarize([
      { task: 'demo', skill: 'paper-custom-recipes', condition: 'skills', repeat: 1, ...pass, usage: { skills: ['paper-custom-recipes'] } },
      { task: 'demo', skill: 'paper-custom-recipes', condition: 'none', repeat: 1, ...noCompile, usage: { skills: [] } },
    ]);
    assert.match(md, /\| skills \| 1\/1 \|/);
    assert.match(md, /\| none \| 0\/1 \|/);
    assert.match(md, /\| demo \| 1\/1 \| 0\/1 \| 1\/1 \|/);
    assert.match(md, /\| demo \| none \| 1 \| no \|/);
  });
});
