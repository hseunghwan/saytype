import { expect, test } from 'vitest'
import { strings } from '../src/strings'

/** Every text of a table by its path. Functions run with both answers to a yes/no question. */
function texts(value: unknown, path = ''): [string, string][] {
  if (typeof value === 'string') return [[path, value]]
  if (typeof value === 'function') return [2, true, false].flatMap((arg) => texts(value(arg, arg, arg), `${path}(${arg})`))
  if (typeof value === 'object' && value) return Object.entries(value).flatMap(([key, inner]) => texts(inner, `${path}.${key}`))
  return []
}

const en = new Map(texts(strings('en')))
const ko = new Map(texts(strings('ko')))
const placeholders = (text: string) => (text.match(/\{\w+\}/g) ?? []).toSorted()

test('both languages have the same texts', () => {
  expect([...ko.keys()]).toEqual([...en.keys()])
})

test('no text is empty, apart from the practice fields that start empty', () => {
  const empty = [...en, ...ko].filter(([, text]) => !text.trim()).map(([path]) => path)
  expect(new Set(empty)).toEqual(new Set(['.setup.practice.dictate.start', '.setup.practice.translate.start']))
})

test('the same shortcuts are named in both languages', () => {
  for (const [path, text] of en) expect(placeholders(ko.get(path) ?? ''), path).toEqual(placeholders(text))
})

test('Korean is translated', () => {
  const same = [...ko].filter(([, text]) => text && !/[가-힣]/.test(text)).map(([path]) => path)
  expect(same).toEqual(['.setup.privacy.anthropic'])
})

test('the part to select is in the practice sentence', () => {
  for (const lang of ['en', 'ko'] as const) {
    const { start, part } = strings(lang).setup.practice.selection
    expect(start).toContain(part)
  }
})
