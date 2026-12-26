// Stands in for the Rust side when the pages run in a plain browser. Only the dev server loads it.
import { emit } from '@tauri-apps/api/event'
import { mockIPC, mockWindows } from '@tauri-apps/api/mocks'
import type {
  ErrorKind, HeatCell, HistoryEntry, LocalServer, Notice, Platform, ServerCheck, Session, Settings, SetupStep, Shortcuts, Term, VoiceMode,
} from './api'
import { DEFAULT_SHORTCUTS } from './lib/shortcut'

/**
 * page, step, lang=ko|en, theme=dark, data=empty, setup=unfinished|fresh, os=linux, hold=0, paste=0,
 * server=<ServerCheck kind>|none, local=<LocalServer state>|noPython|noFolder|adopted, targets=en,ja,
 * session=<state>, mode=translate|edit|selection|draft, error=<ErrorKind>, notice=<Notice kind>, undo=0, copied=1, elapsed=<seconds>, floating=1,
 * mic=none|blocked, taken=dictate|edit|translate, slow=<ms>, fail=<command>
 */
export function mockStep(search: string) {
  return (new URLSearchParams(search).get('step') ?? undefined) as SetupStep | undefined
}

const DAY = 86_400_000

const KO_ENTRIES: [string, string, VoiceMode, HistoryEntry['status'], string | null][] = [
  ['오늘 저녁 일곱 시에 어 강남역에서 만나요', '오늘 저녁 7시에 강남역에서 만나요.', { kind: 'dictation' }, 'ok', '카카오톡'],
  ['수프 레시피 고마워요 이번 주에 아이들이 두 번이나 해 달라고 했어요', 'Thank you for the soup recipe. The kids asked for it twice this week.', { kind: 'translation', target: 'en' }, 'ok', 'Outlook'],
  ['정중하게 바꾸고 마지막에 고맙다고 해 줘', '3층 프린터가 또 고장 났어요. 혹시 확인해 주실 수 있을까요? 감사합니다.', { kind: 'rewrite', scope: 'all' }, 'ok', 'Slack'],
  ['', '', { kind: 'dictation' }, 'silent', 'Chrome'],
  ['', '', { kind: 'dictation' }, 'failed', '메모장'],
  ['음 독서 모임이 어 금요일 일곱 시로 아니 일곱 시 반으로 바뀌었어요 다들 질문 하나씩 가져와 주세요', '독서 모임이 금요일 7시 반으로 바뀌었어요. 다들 질문 하나씩 가져와 주세요.', { kind: 'dictation' }, 'ok', 'Notion'],
  ['', '', { kind: 'rewrite', scope: 'selection' }, 'cancelled', 'Word'],
  ['김 과장님께 보낼 감사 메일 초안 써 줘', '김 과장님, 안녕하세요.\n지난주 회의에서 자료를 꼼꼼히 챙겨 주셔서 감사합니다. 덕분에 일정에 맞춰 마무리할 수 있었습니다.\n다음 주에 정리된 내용을 공유드리겠습니다.', { kind: 'helpMeWrite' }, 'ok', 'Outlook'],
  ['내일 오전 열 시에 팀 회의가 있어요 회의 자료는 오늘 저녁까지 보내 주세요', '내일 오전 10시에 팀 회의가 있어요. 회의 자료는 오늘 저녁까지 보내 주세요.', { kind: 'dictation' }, 'ok', 'Teams'],
]

function history(): HistoryEntry[] {
  const now = Date.now()
  return Array.from({ length: 24 }, (_, i) => {
    const [rawText, refinedText, mode, status, app] = KO_ENTRIES[i % KO_ENTRIES.length]!
    return {
      id: 100 - i,
      createdAt: now - (i < 5 ? i * 11 * 60_000 : Math.floor(i / 3) * DAY + i * 7 * 60_000),
      mode, rawText, refinedText, status, app,
      audioPath: i === 14 ? null : `C:/audio/${i}.wav`,
      durationMs: 3_000 + i * 900,
      wordCount: refinedText.split(/\s+/).filter(Boolean).length,
    }
  })
}

const isoDate = (date: Date) => [date.getFullYear(), date.getMonth() + 1, date.getDate()].map((n) => String(n).padStart(2, '0')).join('-')

function heat(weeks: number, empty: boolean): HeatCell[] {
  const today = new Date()
  const days = (weeks - 1) * 7 + today.getDay() + 1
  return Array.from({ length: days }, (_, i) => {
    const wave = Math.max(0, Math.sin(i * 1.7) + Math.sin(i * 0.33))
    const level = empty || i < 60 ? 0 : Math.min(4, Math.round(wave * 2))
    return { date: isoDate(new Date(today.getFullYear(), today.getMonth(), today.getDate() - days + 1 + i)), count: level * 6, level }
  })
}

/** Three quiet seconds, so that the player has something to play. */
function wav(): ArrayBuffer {
  const rate = 8_000
  const samples = rate * 3
  const view = new DataView(new ArrayBuffer(44 + samples * 2))
  const text = (at: number, s: string) => [...s].forEach((c, i) => view.setUint8(at + i, c.charCodeAt(0)))
  text(0, 'RIFF'); view.setUint32(4, 36 + samples * 2, true); text(8, 'WAVEfmt ')
  view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true)
  view.setUint32(24, rate, true); view.setUint32(28, rate * 2, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true)
  text(36, 'data'); view.setUint32(40, samples * 2, true)
  for (let i = 0; i < samples; i++) view.setInt16(44 + i * 2, Math.sin(i / 6) * 2_000, true)
  return view.buffer
}

function settingsFrom(q: URLSearchParams): Settings {
  const setup = q.get('setup')
  const fresh = setup === 'fresh'
  const localFolder = q.has('local') ? 'C:\\Users\\me\\saytype\\server' : null
  return {
    server: {
      baseUrl: q.get('server') === 'none' ? '' : localFolder ? 'http://127.0.0.1:8787/v1' : 'http://100.64.0.1:8787/v1',
      token: q.get('server') === 'none' ? '' : 'mock-token-3f9a',
      sttModel: 'whisper-1',
      llmModel: 'default',
      localFolder,
    },
    recognitionLanguage: null,
    translationTargets: q.has('targets') ? q.get('targets')!.split(',').filter(Boolean) : ['en', 'ja'],
    languageVariants: ['en-US'],
    appearance: q.get('theme') === 'dark' ? 'dark' : q.get('theme') === 'light' ? 'light' : 'system',
    uiLanguage: q.get('lang') === 'ko' ? 'ko' : q.get('lang') === 'en' ? 'en' : null,
    retention: q.get('retention') === 'never' ? 'never' : 'forever',
    recordingLimitSeconds: 900,
    polishEnabled: true,
    shortcuts: DEFAULT_SHORTCUTS,
    microphone: null,
    floatingButton: q.get('floating') === '1',
    launchAtLogin: true,
    onboarding: {
      privacyAccepted: !fresh,
      passed: setup === 'unfinished' ? ['privacy', 'server'] : [],
      practiced: setup === 'unfinished' || fresh ? [] : ['practiceDictate', 'practiceEdit', 'practiceTranslate'],
      finished: !setup,
    },
  }
}

function localFrom(raw: string | null): LocalServer {
  switch (raw) {
    case 'installing':
    case 'starting':
      return { state: raw }
    case 'running':
    case 'adopted':
      return { state: 'running', adopted: raw === 'adopted', phoneUrl: raw === 'running' ? 'http://100.64.0.1:8787/v1' : null }
    case 'crashed':
      return { state: 'failed', reason: raw, detail: 'RuntimeError: Library cublas64_12.dll is not found or cannot be loaded' }
    case 'noPython':
    case 'noFolder':
      return { state: 'failed', reason: raw, detail: '' }
    default:
      return { state: 'off' }
  }
}

function modeFrom(raw: string | null, target: string): VoiceMode {
  switch (raw) {
    case 'translate':
      return { kind: 'translation', target }
    case 'edit':
      return { kind: 'rewrite', scope: 'all' }
    case 'selection':
      return { kind: 'rewrite', scope: 'selection' }
    case 'draft':
      return { kind: 'helpMeWrite' }
    default:
      return { kind: 'dictation' }
  }
}

function sessionFrom(q: URLSearchParams, mode: VoiceMode): Session {
  switch (q.get('session')) {
    case 'starting':
      return { state: 'starting', mode }
    case 'recording':
      return { state: 'recording', mode, elapsedMs: Number(q.get('elapsed') ?? 7) * 1000, limitMs: 900_000 }
    case 'transcribing':
    case 'thinking':
      return { state: 'processing', mode, phase: q.get('session') as 'transcribing' | 'thinking' }
    case 'success':
      return { state: 'success', mode, canUndo: q.get('undo') !== '0', copied: q.get('copied') === '1' }
    case 'error':
      return { state: 'error', error: (q.get('error') ?? 'unknown') as ErrorKind, canRetry: q.get('retry') === '1' }
    default:
      return { state: 'idle' }
  }
}

const wait = (ms: number) => new Promise((done) => setTimeout(done, ms))

export function installMock(search: string) {
  const q = new URLSearchParams(search)
  const empty = q.get('data') === 'empty'
  const platform: Platform = {
    os: q.get('os') === 'linux' ? 'linux' : 'windows',
    version: '0.1.0',
    canHold: q.get('hold') !== '0' && q.get('os') !== 'linux',
    escCancels: q.get('os') !== 'linux',
    needsPastePermission: q.get('os') === 'linux',
    canRunServer: q.get('os') !== 'linux',
  }
  let settings = settingsFrom(q)
  let local = localFrom(q.get('local'))
  let session = sessionFrom(q, modeFrom(q.get('mode'), settings.translationTargets[0] ?? 'en'))
  let entries = empty ? [] : history()
  let mayPaste = q.get('paste') === '1'
  let terms: Term[] = empty
    ? []
    : ['Qdrant', '강남역', 'SayType', 'Tailscale', '김민지 과장', 'faster-whisper', 'Pretendard', '분기 실적 보고'].map((term, i) => ({
        id: i + 1, term, source: i % 3 === 0 ? 'auto' : 'manual', createdAt: Date.now() - i * DAY,
      }))

  let speaking: ReturnType<typeof setInterval> | undefined
  function speak(on: boolean) {
    clearInterval(speaking)
    if (!on) return
    let step = 0
    speaking = setInterval(() => {
      step++
      void emit('levels', [0, 1, 2, 3, 4].map((i) => 0.35 + 0.6 * Math.abs(Math.sin(step / 5 + i))))
    }, 50)
  }
  function setSession(next: Session) {
    session = next
    speak(next.state === 'recording')
    void emit('session', next)
  }
  function setLocal(next: LocalServer) {
    local = next
    void emit('local-server', next)
  }
  async function bootLocal() {
    setLocal({ state: 'installing' })
    await wait(1_500)
    setLocal({ state: 'starting' })
    await wait(1_500)
    setLocal({ state: 'running', adopted: false, phoneUrl: 'http://100.64.0.1:8787/v1' })
  }

  const check = (): ServerCheck => {
    const kind = (q.get('server') ?? 'ready') as ServerCheck['kind']
    return kind === 'ready' ? { kind, sttModel: 'large-v3-turbo', llmModel: 'haiku' } : { kind }
  }

  const commands: Record<string, (args: any) => unknown> = {
    platform: () => platform,
    get_settings: () => settings,
    save_settings: ({ settings: next }: { settings: Settings }) => (settings = next),
    history: () => entries,
    delete_entry: ({ id }) => void (entries = entries.filter((e) => e.id !== id), emit('records')),
    clear_history: () => void (entries = [], emit('records')),
    expired_count: ({ retention }) => ({ never: entries.length, day: 17, week: 3, month: 0, year: 0, forever: 0 })[retention as Settings['retention']],
    retry_entry: async ({ id }) => {
      await wait(1_200)
      const entry = { ...entries.find((e) => e.id === id)!, status: 'ok' as const, rawText: '다시 받아쓴 문장이에요', refinedText: '다시 받아쓴 문장이에요.' }
      entries = entries.map((e) => (e.id === id ? entry : e))
      void emit('records')
      return entry
    },
    entry_audio: () => wav(),
    stats: ({ weeks }) => ({
      stats: empty
        ? { words: 0, dictationMs: 0, timeSavedMs: 0, wordsPerMinute: 0, activeDays: 0, currentStreak: 0, longestStreak: 0 }
        : { words: 12_840, dictationMs: 5_820_000, timeSavedMs: 13_500_000, wordsPerMinute: 132, activeDays: 74, currentStreak: 6, longestStreak: 19 },
      heat: heat(weeks, empty),
    }),
    terms: () => terms,
    add_term: ({ term }) => {
      if (terms.some((t) => t.term === term)) return false
      terms = [{ id: Date.now(), term, source: 'manual', createdAt: Date.now() }, ...terms]
      return true
    },
    rename_term: ({ id, term }) => {
      terms = terms.map((t) => (t.id === id ? { ...t, term } : t))
      return true
    },
    delete_terms: ({ ids }: { ids: number[] }) => void (terms = terms.filter((t) => !ids.includes(t.id))),
    address_problem: ({ address }: { address: string }) =>
      !address.trim() ? 'empty' : /^(?!https?:)\w+:\/\//.test(address) ? 'notHttp' : /\s/.test(address.trim()) ? 'malformed' : null,
    check_server: async () => {
      await wait(150)
      return check()
    },
    local_server: () => local,
    use_local_server: ({ folder }) => {
      settings = { ...settings, server: { ...settings.server, baseUrl: 'http://127.0.0.1:8787/v1', token: 'mock-token-3f9a', localFolder: folder ?? 'C:\\Users\\me\\AppData\\Local\\SayType\\server' } }
      void bootLocal()
      return settings
    },
    start_local_server: () => void bootLocal(),
    stop_local_server: () => setLocal({ state: 'off' }),
    pick_server_folder: () => 'D:\\work\\saytype\\server',
    found_server_folders: () => (empty ? [] : ['C:\\Users\\me\\saytype\\server']),
    microphones: () => (q.get('mic') === 'none' ? [] : ['마이크(Realtek(R) Audio)', 'Headset Microphone (Jabra Evolve2 65)']),
    start_mic_test: () => {
      if (q.has('mic')) throw q.get('mic') === 'blocked' ? 'permission' : 'audioFailed'
      speak(true)
    },
    stop_mic_test: () => speak(false),
    shortcut_problem: ({ shortcuts, field }: { shortcuts: Shortcuts; field: keyof Shortcuts }) => {
      const value = shortcuts[field]
      if (!/Ctrl|Alt|Super/.test(value)) return 'invalid'
      if (Object.values(shortcuts).filter((other) => other === value).length > 1) return 'duplicate'
      return value === 'Ctrl+Alt+Delete' || q.get('taken') === field ? 'taken' : null
    },
    paste_permission: () => mayPaste,
    request_paste_permission: async () => {
      await wait(800)
      return (mayPaste = q.get('paste') !== 'denied')
    },
    start_session: ({ action, target }) => {
      const mode = modeFrom(action === 'dictate' ? null : action, target ?? settings.translationTargets[0] ?? 'en')
      setSession({ state: 'recording', mode, elapsedMs: 0, limitMs: settings.recordingLimitSeconds * 1000 })
    },
    set_target: ({ target }) => {
      if (session.state === 'recording') setSession({ ...session, mode: { kind: 'translation', target } })
    },
    stop_session: async () => {
      if (session.state !== 'recording') return
      const { mode } = session
      setSession({ state: 'processing', mode, phase: 'transcribing' })
      await wait(700)
      setSession({ state: 'processing', mode, phase: 'thinking' })
      await wait(700)
      setSession({ state: 'success', mode, canUndo: true, copied: false })
      await wait(3_000)
      setSession({ state: 'idle' })
    },
    cancel_session: () => setSession({ state: 'idle' }),
    undo_insert: () => {
      throw 'The text changed'
    },
    session: () => session,
  }

  mockWindows('main')
  mockIPC(
    async (command, args) => {
      if (q.has('slow')) await wait(Number(q.get('slow')))
      if (q.get('fail') === command) throw 'os error 5: access is denied'
      return commands[command]?.(args)
    },
    { shouldMockEvents: true },
  )

  speak(session.state === 'recording')
  const notice = q.get('notice')
  if (notice) setTimeout(() => void emit('notice', (notice === 'learned' ? { kind: notice, words: ['Qdrant'] } : { kind: notice }) as Notice), 200)
  // Lets a check script play the part of the Rust side.
  Object.assign(window, { mockEmit: emit, mockCommands: commands })
}
