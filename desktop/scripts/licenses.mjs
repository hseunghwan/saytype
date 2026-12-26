// Collects the licences of everything the app contains in licenses/third-party.txt, which ships with it.
import { execFileSync } from 'node:child_process'
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const ours = new Set(['saytype', 'saytype-core'])
const isLicense = (name) => /^(licen[cs]e|copying|notice|unlicense)/i.test(name)

const host = execFileSync('rustc', ['-vV'], { encoding: 'utf8' }).match(/^host: (.*)$/m)[1]
const metadata = JSON.parse(
  execFileSync('cargo', ['metadata', '--format-version', '1', '--locked', '--filter-platform', host], {
    cwd: root,
    encoding: 'utf8',
    maxBuffer: 1 << 28,
  }),
)

const nodes = new Map(metadata.resolve.nodes.map((node) => [node.id, node]))
const shipped = new Set()
const visit = (id) => {
  if (shipped.has(id)) return
  shipped.add(id)
  // Tools that only build or test the app are not part of it.
  for (const dep of nodes.get(id).deps) if (dep.dep_kinds.some((kind) => kind.kind === null)) visit(dep.pkg)
}
metadata.packages.filter((p) => ours.has(p.name)).forEach((p) => visit(p.id))

const parts = metadata.packages
  .filter((p) => shipped.has(p.id) && !ours.has(p.name))
  .map((p) => ({ name: `${p.name} ${p.version}`, license: p.license, home: p.repository, folder: dirname(p.manifest_path) }))
for (const name of ['react', 'react-dom', 'scheduler', '@tauri-apps/api']) {
  const beside = join(root, 'node_modules', '.pnpm', 'node_modules', name)
  const folder = existsSync(beside) ? beside : join(root, 'node_modules', name)
  const { version, license } = JSON.parse(readFileSync(join(folder, 'package.json'), 'utf8'))
  parts.push({ name: `${name} ${version}`, license, folder })
}

// Many packages share one text, so each text appears once below the packages that use it.
const users = new Map()
for (const { name, license, home, folder } of parts.sort((a, b) => a.name.localeCompare(b.name))) {
  const texts = readdirSync(folder, { withFileTypes: true })
    .filter((f) => f.isFile() && isLicense(f.name))
    .map((f) => readFileSync(join(folder, f.name), 'utf8').replaceAll('\r\n', '\n').trim())
  for (const text of texts.length ? texts : [`Licence: ${license}. This package includes no licence text. Its source: ${home}`]) {
    users.set(text, [...(users.get(text) ?? []), `${name} (${license})`])
  }
}

const rule = '='.repeat(100)
const body = [...users].map(([text, names]) => `${rule}\n${names.join('\n')}\n\n${text}\n`)
writeFileSync(join(root, 'licenses', 'third-party.txt'), `SayType contains these packages.\n\n${body.join('\n')}`)
console.log(`licenses: ${parts.length} packages, ${users.size} texts`)
