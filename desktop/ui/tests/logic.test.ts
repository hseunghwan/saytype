import { describe, expect, test } from 'vitest'
import type { HistoryEntry, Platform, Settings, Term, VoiceMode } from '../src/api'
import { MAX_TERM_LENGTH, filterTerms, termProblem } from '../src/lib/dictionary'
import { clockText, durationText, errorText, localDate } from '../src/lib/format'
import { canRetry, groupByDay, searchEntries } from '../src/lib/history'
import { homeCards, serverState } from '../src/lib/homeCards'
import { languageName, matchesLanguage, spokenLanguages, translationLanguages, variantName } from '../src/lib/languages'
import { canContinue, practiceOutcome } from '../src/lib/practice'
import { recordingClock } from '../src/lib/session'
import { nextStep, previousStep, resumeStep, setupSteps } from '../src/lib/setupPlan'
import { strings, uiLang } from '../src/strings'

const windows: Platform = { os: 'windows', version: '0', canHold: true, escCancels: true, needsPastePermission: false, canRunServer: true }
const linux: Platform = { os: 'linux', version: '0', canHold: false, escCancels: false, needsPastePermission: true, canRunServer: false }

const settings: Settings = {
  server: { baseUrl: 'http://100.64.0.1:8787/v1', token: 't', sttModel: 'whisper-1', llmModel: 'default', localFolder: null },
  recognitionLanguage: null, translationTargets: [], languageVariants: [], appearance: 'system', uiLanguage: null, retention: 'forever',
  recordingLimitSeconds: 900, polishEnabled: true, shortcuts: { dictate: 'Ctrl+Alt+Space', edit: 'Ctrl+Alt+E', translate: 'Ctrl+Alt+Shift+Space' },
  microphone: null, floatingButton: false, launchAtLogin: true,
  onboarding: { privacyAccepted: true, passed: [], practiced: [], finished: true },
}

describe('practice', () => {
  const dictation: VoiceMode = { kind: 'dictation' }
  const editAll: VoiceMode = { kind: 'rewrite', scope: 'all' }
  const editPart: VoiceMode = { kind: 'rewrite', scope: 'selection' }

  test('waits until the text has changed', () => {
    expect(practiceOutcome('practiceDictate', '', '', dictation, false)).toBe('waiting')
    expect(practiceOutcome('practiceDictate', '', '  \n', dictation, false)).toBe('waiting')
    expect(practiceOutcome('practiceEdit', 'start', 'start', editAll, false)).toBe('waiting')
  })
  test('text that lands before the session reports success is not taken for typing', () => {
    expect(practiceOutcome('practiceDictate', '', 'Book club', null, true)).toBe('waiting')
    expect(practiceOutcome('practiceDictate', '', 'Book club', dictation, false)).toBe('spoken')
  })
  test('tells typing and other voice features apart', () => {
    expect(practiceOutcome('practiceDictate', '', 'typed', null, false)).toBe('typed')
    expect(practiceOutcome('practiceDictate', '', 'text', { kind: 'helpMeWrite' }, false)).toBe('otherMode')
    expect(practiceOutcome('practiceTranslate', '', 'text', dictation, false)).toBe('otherMode')
    expect(practiceOutcome('practiceTranslate', '', 'text', { kind: 'translation', target: 'ja' }, false)).toBe('spoken')
  })
  test('the selection step needs a selection, the edit step takes either', () => {
    expect(practiceOutcome('practiceSelection', 'a b', 'x', editAll, false)).toBe('otherMode')
    expect(practiceOutcome('practiceSelection', 'a b', 'a x', editPart, false)).toBe('spoken')
    expect(practiceOutcome('practiceEdit', 'a b', 'a x', editPart, false)).toBe('spoken')
  })
  test('typed text may go on, another feature may not', () => {
    expect((['waiting', 'typed', 'spoken', 'otherMode'] as const).filter(canContinue)).toEqual(['typed', 'spoken'])
  })
})

describe('setup plan', () => {
  test('the permission step is only for systems that need it', () => {
    expect(setupSteps(windows)).not.toContain('permissions')
    expect(nextStep('microphone', windows)).toBe('shortcuts')
    expect(nextStep('microphone', linux)).toBe('permissions')
    expect(previousStep('privacy', linux)).toBeNull()
    expect(nextStep('summary', windows)).toBe('summary')
  })
  test('resumes after the last passed step, but never before consent', () => {
    const flags = settings.onboarding
    expect(resumeStep({ ...flags, privacyAccepted: false, passed: ['server'] }, windows)).toBe('privacy')
    expect(resumeStep({ ...flags, passed: ['privacy', 'server'] }, windows)).toBe('microphone')
    expect(resumeStep({ ...flags, passed: setupSteps(windows) }, windows)).toBe('summary')
  })
})

describe('history', () => {
  const entry = (id: number, at: Date, more: Partial<HistoryEntry> = {}): HistoryEntry => ({
    id, createdAt: at.getTime(), mode: { kind: 'dictation' }, rawText: 'raw', refinedText: `text ${id}`, audioPath: 'a.wav', status: 'ok', durationMs: 1000, wordCount: 2, app: null, ...more,
  })

  test('groups by local day, newest first, across a month boundary', () => {
    const now = new Date(2026, 2, 1, 0, 5)
    const days = groupByDay([entry(1, new Date(2026, 1, 27, 12)), entry(2, new Date(2026, 1, 28, 23, 59)), entry(3, new Date(2026, 2, 1, 0, 1)), entry(4, new Date(2026, 2, 1, 0, 4))], now)
    expect(days.map((day) => [day.label, day.entries.map((e) => e.id)])).toEqual([['today', [4, 3]], ['yesterday', [2]], ['date', [1]]])
  })
  test('searches the final text, the heard text and the app', () => {
    const now = new Date()
    const all = [entry(1, now, { refinedText: 'Hello There' }), entry(2, now, { rawText: 'um hello' }), entry(3, now, { app: 'Hello.exe' }), entry(4, now)]
    expect(searchEntries(all, ' hello ').map((e) => e.id)).toEqual([1, 2, 3])
    expect(searchEntries(all, ' ')).toHaveLength(4)
  })
  test('only recordings that are not edits can run again', () => {
    const now = new Date()
    expect(canRetry(entry(1, now))).toBe(true)
    expect(canRetry(entry(1, now, { audioPath: null }))).toBe(false)
    expect(canRetry(entry(1, now, { mode: { kind: 'rewrite', scope: 'all' } }))).toBe(false)
  })
})

describe('formats', () => {
  const [en, ko] = [strings('en'), strings('ko')]
  test('durations', () => {
    expect(durationText(59_999, en)).toBe('59 sec')
    expect(durationText(60_000, ko)).toBe('1분')
    expect(durationText(3_600_000, en)).toBe('1 hr')
    expect(durationText(3_600_000 + 25 * 60_000, ko)).toBe('1시간 25분')
  })
  test('clocks', () => {
    expect(clockText(0)).toBe('0:00')
    expect(clockText(65_900)).toBe('1:05')
    expect(recordingClock(7_000, 900_000)).toEqual({ ms: 7_000, left: false })
    expect(recordingClock(840_000, 900_000)).toEqual({ ms: 60_000, left: true })
    expect(recordingClock(899_200, 900_000)).toEqual({ ms: 1_000, left: true })
    expect(recordingClock(901_000, 900_000)).toEqual({ ms: 0, left: true })
  })
  test('a heatmap date is a local day', () => {
    expect(localDate('2026-03-01').getDate()).toBe(1)
  })
  test('known errors have words, others show their own text', () => {
    expect(errorText('network', en)).toEqual({ title: en.errors.network })
    expect(errorText('disk full', en)).toEqual({ title: en.errors.unknown, detail: 'disk full' })
    expect(errorText('toString', en).detail).toBe('toString')
  })
})

describe('home cards', () => {
  const off = { state: 'off' } as const
  const ready = { kind: 'ready', sttModel: null, llmModel: null } as const
  const found = { local: off, check: ready, mayPaste: true, taken: [] }
  const here: Settings = { ...settings, server: { ...settings.server, localFolder: 'C:/s' } }

  test('nothing to do when all is well', () => {
    expect(homeCards(settings, found)).toEqual([])
    expect(serverState(settings, off, ready).chip).toBe('ready')
  })
  test('a gateway that is starting here is not an error', () => {
    expect(serverState(here, { state: 'starting' }, { kind: 'unreachable' })).toEqual({ chip: 'starting', card: null })
  })
  test('says what is wrong', () => {
    const failure = { state: 'failed', reason: 'noPython', detail: '' } as const
    expect(homeCards(here, { ...found, local: failure })).toEqual([{ kind: 'localFailed', failure }])
    expect(homeCards(settings, { ...found, check: { kind: 'wrongToken' }, taken: ['edit'] })).toEqual([{ kind: 'server', problem: 'wrongToken' }, { kind: 'taken', fields: ['edit'] }])
  })
  test('an unfinished setup covers what setup will ask for', () => {
    const fresh: Settings = { ...settings, server: { ...settings.server, baseUrl: '' }, onboarding: { ...settings.onboarding, finished: false } }
    expect(homeCards(fresh, { ...found, check: null, mayPaste: false })).toEqual([{ kind: 'setup' }])
  })
})

describe('dictionary', () => {
  const terms: Term[] = [{ id: 1, term: 'Qdrant', source: 'auto', createdAt: 0 }, { id: 2, term: '강남역', source: 'manual', createdAt: 0 }]
  test('problems', () => {
    expect(termProblem('  ', null, terms)).toBe('empty')
    expect(termProblem('a'.repeat(MAX_TERM_LENGTH), null, terms)).toBeNull()
    expect(termProblem('a'.repeat(MAX_TERM_LENGTH + 1), null, terms)).toBe('tooLong')
    expect(termProblem(' Qdrant ', null, terms)).toBe('duplicate')
    expect(termProblem('Qdrant', terms[0]!, terms)).toBeNull()
  })
  test('filter and search', () => {
    expect(filterTerms(terms, 'auto', '')).toEqual([terms[0]])
    expect(filterTerms(terms, 'all', 'QDR')).toEqual([terms[0]])
    expect(filterTerms(terms, 'manual', 'qdr')).toEqual([])
  })
})

describe('languages', () => {
  test('names', () => {
    expect(languageName('en', 'ko')).toBe('영어')
    expect(languageName('jw', 'en')).toBe('Javanese')
    expect(variantName('en-GB', 'ko')).toBe('영국')
    expect(variantName('zh-TW', 'en')).toBe('Taiwan · 繁體')
  })
  test('found by local, native and English name', () => {
    const find = (query: string) => spokenLanguages('ko').filter((option) => matchesLanguage(option, query)).map((option) => option.code)
    expect(find('일본')).toEqual(['ja'])
    expect(find('日本')).toEqual(['ja'])
    expect(find('japan')).toEqual(['ja'])
    expect(translationLanguages('en')).toHaveLength(20)
  })
  test('the app follows the system language unless told otherwise', () => {
    expect(uiLang(settings, 'ko-KR')).toBe('ko')
    expect(uiLang(settings, 'fr')).toBe('en')
    expect(uiLang({ ...settings, uiLanguage: 'en' }, 'ko-KR')).toBe('en')
  })
})
