import path from 'node:path';
import fs from 'node:fs/promises';
import {execFileSync} from 'node:child_process';

const root = process.cwd();
const cache = path.join(root, '.cache/web');
const go = (args, env = {}) => execFileSync('go', args, {
  cwd: root, encoding: 'utf8', env: {...process.env, ...env},
});
const library = go(['list', '-m', '-f', '{{.Dir}}', 'github.com/climit-cc/climit']).trim();
const {buildSite} = await import(path.join(library, 'web/build.mjs'));
const page = JSON.parse(go(['run', 'github.com/climit-cc/climit/cmd/site-config', 'climit.yaml']));
page.help = '<p>Edit the YAMLScript source and choose a compiler stage in each output. Compilation runs in this browser. Programs are never evaluated.</p>';
const assets = path.resolve('../../www/src/assets/playground');
await buildSite({root, source: import.meta.dirname, cache, go,
  workspace: go(['env', 'GOWORK']).trim() || 'off',
  directories: [root, library], repositoryURL: page.repositoryURL, page,
  license: path.resolve('../../License'),
  processor: {wasm: path.join(assets, 'runtime.wasm'), support: path.join(assets, 'wasm_exec.js'),
    entry: path.join(import.meta.dirname, 'worker.js')}});
const target = path.resolve('../../www/src/tui');
await fs.rm(target, {recursive: true, force: true});
await fs.cp(path.join(cache, 'site'), target, {recursive: true});
const legacy = path.resolve('../../www/src/ys');
await fs.rm(legacy, {recursive: true, force: true});
await fs.mkdir(legacy, {recursive: true});
await fs.copyFile(new URL('redirect.html', import.meta.url), path.join(legacy, 'index.html'));
