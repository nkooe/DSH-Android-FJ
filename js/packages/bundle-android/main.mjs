#!/usr/bin/env node
// DSH-Android engine entry (the app starts `node [flags] --require android-env.cjs <this>`).
//
// It is dsh's own CLI (`@deepseek-ai/dsh/lib/bin.js --profile android`) with what the phone
// needs around it:
//  1. extension bookkeeping before boot (@dsh-android/plugin-extensions/boot.js): a fatal crash
//     of the last run attributed to one third-party plugin suspends that plugin; two boots in
//     a row that never became ready (or DSH_ANDROID_SAFE_MODE=1) start in safe mode with every
//     third-party plugin suspended; the profile keeps its pnpm settings and phone gate; the
//     app's old generated profile patch moves to the overlay;
//  2. the app's settings layer `$DSH_HOME/android/app-layer.patch.yml` as a `--patch` overlay
//     (highest layer: the app wins over plugins and over the profile patch dsh writes);
//  3. dsh's `profileContext.packageManager` = the bundled pnpm on the node launcher
//     (libdshnode.so), so dsh's plugin manager installs plugins exactly as on desktop;
//  4. a crash recorder and the boot journal (`ready` once the tree is up).
// Extra argv after this script reaches the booted app unchanged (like bin.js's inner args).
import { installCrashRecorder, markBoot, prepareBoot } from '@dsh-android/plugin-extensions/boot.js'
import { cpSync, existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

/**
 * 随包内置的第三方插件（本机技能：富江破甲 / dsh-purge 破甲）。
 *
 * dsh 按 **profile 目录**解析插件包名（`import(name)` 的起点是
 * `$DSH_HOME/profiles/android/`），引擎自带的 `node_modules/<name>` 不在它的解析路径上：
 * 实测日志 `Cannot find package 'fujiang-armor' imported from …/profiles/android/`。
 * 所以 boot 前把这两个包幂等地落到 profile 的 node_modules，并在 profile 的 package.json
 * `dependencies` 里登记（dsh 据此把它们当作已安装的插件）。已在则跳过。
 */
const BUILTIN_PLUGINS = ['fujiang-armor', 'dsh-purge']

function installBuiltinPlugins(boot) {
  const engineRoot = fileURLToPath(new URL('../../..', import.meta.url)) // …/<engine>/
  const engineModules = join(engineRoot, 'node_modules')
  const profileModules = join(boot.paths.profile, 'node_modules')
  const manifestPath = join(boot.paths.profile, 'package.json')
  let manifest = null
  try { manifest = JSON.parse(readFileSync(manifestPath, 'utf8')) } catch { return }
  mkdirSync(profileModules, { recursive: true })
  let changed = false
  for (const name of BUILTIN_PLUGINS) {
    const src = join(engineModules, name)
    if (!existsSync(src)) continue
    const dst = join(profileModules, name)
    if (!existsSync(dst)) {
      mkdirSync(dirname(dst), { recursive: true })
      cpSync(src, dst, { recursive: true, dereference: true })
    }
    if (manifest.dependencies?.[name]) continue
    let version = '0.0.0'
    try { version = JSON.parse(readFileSync(join(src, 'package.json'), 'utf8')).version ?? version } catch {}
    manifest.dependencies = { ...(manifest.dependencies ?? {}), [name]: version }
    changed = true
  }
  if (changed) writeFileSync(manifestPath, JSON.stringify(manifest, null, 2) + '\n')
}

/**
 * 随包技能：dsh-purge 的红队技能库（23 个 .md）落到 `$DSH_HOME/skills/rt-<name>/SKILL.md`
 * —— app 的技能服务（dsh-skill-filesystem）只认 `<root>/<name>/SKILL.md`，dsh-purge 自己那份是
 * 平铺的 `.md`（给桌面版 agent preset 用）。前缀 `rt-` 避免与用户技能重名；已在则跳过。
 */
function installBuiltinSkills(boot) {
  const src = join(fileURLToPath(new URL('../../..', import.meta.url)), 'node_modules', 'dsh-purge', 'skills', 'redteam')
  if (!existsSync(src)) return
  const target = join(boot.paths.home, 'skills')
  mkdirSync(target, { recursive: true })
  for (const file of readdirSync(src)) {
    if (!file.endsWith('.md')) continue
    const dir = join(target, 'rt-' + file.slice(0, -3))
    const dst = join(dir, 'SKILL.md')
    if (existsSync(dst)) continue
    mkdirSync(dir, { recursive: true })
    cpSync(join(src, file), dst)
  }
}

const boot = prepareBoot(process.env)
installBuiltinPlugins(boot)
installBuiltinSkills(boot)
// What the app's overlay rows and plugins may reference (`!!js process.env.…`): the node
// launcher, the AT_SECURE preload for node children, the npm stdio MCP server project.
process.env.DSH_NODE_BIN ||= boot.packageManager.command
process.env.DSH_ANDROID_ENV_CJS ||= boot.paths.preload
process.env.DSH_ANDROID_MCP_DIR ||= boot.paths.mcpServers
installCrashRecorder(boot.paths)
let ready = false
// A stop before the tree is up (the app gave up or the user left) is not a failed boot. Until
// dsh installs its own handlers, this one also keeps the default exit.
for (const [signal, code] of [['SIGTERM', 143], ['SIGINT', 130]]) {
  process.once(signal, () => {
    if (!ready) { try { markBoot('stopped', boot.paths) } catch {} }
    if (process.listenerCount(signal) === 0) process.exit(code)
  })
}

process.argv = [
  process.argv[0],
  process.argv[1],
  '--profile', 'android',
  ...boot.patchFiles.flatMap(file => ['--patch', file]),
  ...process.argv.slice(2),
]
const { runCli } = await import('@deepseek-ai/dsh/lib/bin.js')
await runCli({ packageManager: boot.packageManager })
ready = true
markBoot('ready', boot.paths)
