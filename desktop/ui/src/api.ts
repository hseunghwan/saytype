// The contract between the windows and the Rust side. Rust types: app/src/api.rs and core/src/.
import { invoke } from '@tauri-apps/api/core'
import { listen } from '@tauri-apps/api/event'

export type VoiceMode =
  | { kind: 'dictation' }
  | { kind: 'translation'; target: string }
  | { kind: 'rewrite'; scope: 'all' | 'selection' }
  | { kind: 'helpMeWrite' }

export type ErrorKind = 'audioFailed' | 'permission' | 'network' | 'auth' | 'timeout' | 'silent' | 'unknown'

export type Session =
  | { state: 'idle' }
  | { state: 'starting'; mode: VoiceMode }
  /** elapsedMs is the time already recorded when the event was sent. */
  | { state: 'recording'; mode: VoiceMode; elapsedMs: number; limitMs: number }
  | { state: 'processing'; mode: VoiceMode; phase: 'transcribing' | 'thinking' }
  /** copied: the user had moved to another window, so the text is on the clipboard instead. */
  | { state: 'success'; mode: VoiceMode; canUndo: boolean; copied: boolean }
  | { state: 'error'; error: ErrorKind; canRetry: boolean }

export type Notice =
  | { kind: 'limitWarning' }
  | { kind: 'limitReached' }
  | { kind: 'microphoneLost' }
  | { kind: 'clipboardBusy' }
  | { kind: 'polishFailed' }
  | { kind: 'learned'; words: string[] }
  /** Edit was pressed with no selection in a text too long to edit as a whole. */
  | { kind: 'selectFirst' }
  | { kind: 'passwordField' }
  | { kind: 'noTargets' }

export type SetupStep =
  | 'privacy' | 'server' | 'microphone' | 'permissions' | 'shortcuts'
  | 'practiceDictate' | 'practiceEdit' | 'practiceSelection' | 'targets' | 'practiceTranslate' | 'summary'

export type Retention = 'never' | 'day' | 'week' | 'month' | 'year' | 'forever'

export interface ServerSettings {
  baseUrl: string
  token: string
  sttModel: string
  llmModel: string
  /** Folder of the gateway this app runs on this PC. null: the gateway runs on another PC. */
  localFolder: string | null
}

export interface Shortcuts { dictate: string; edit: string; translate: string }

export interface Settings {
  server: ServerSettings
  recognitionLanguage: string | null
  translationTargets: string[]
  languageVariants: string[]
  appearance: 'system' | 'light' | 'dark'
  uiLanguage: 'en' | 'ko' | null
  retention: Retention
  recordingLimitSeconds: number
  polishEnabled: boolean
  shortcuts: Shortcuts
  microphone: string | null
  floatingButton: boolean
  launchAtLogin: boolean
  onboarding: { privacyAccepted: boolean; passed: SetupStep[]; practiced: SetupStep[]; finished: boolean }
}

export interface Platform {
  os: 'windows' | 'linux'
  version: string
  /** False where the system reports only key presses, so holding a shortcut to talk is not possible. */
  canHold: boolean
  /** Esc cancels a recording from any app. False on Linux, where only the overlay can cancel. */
  escCancels: boolean
  /** Linux needs the user's permission to type into other apps. */
  needsPastePermission: boolean
  /** The app can run the gateway itself. Windows only. */
  canRunServer: boolean
}

export interface HistoryEntry {
  id: number
  createdAt: number
  mode: VoiceMode
  rawText: string
  refinedText: string
  audioPath: string | null
  status: 'ok' | 'silent' | 'cancelled' | 'failed'
  durationMs: number
  wordCount: number
  app: string | null
}

export interface Term { id: number; term: string; source: 'manual' | 'auto'; createdAt: number }

export interface Stats {
  words: number
  dictationMs: number
  timeSavedMs: number
  wordsPerMinute: number
  activeDays: number
  currentStreak: number
  longestStreak: number
}
/** date is YYYY-MM-DD in local time, level is 0 to 4. The first cell is a Sunday. */
export interface HeatCell { date: string; count: number; level: number }

export type ServerCheck =
  | { kind: 'ready'; sttModel: string | null; llmModel: string | null }
  | { kind: 'badAddress' | 'unreachable' | 'wrongAddress' | 'modelNotReady' | 'noToken' | 'wrongToken' }

export type LocalServer =
  | { state: 'off' }
  /** installing: Python packages are being set up. starting: the speech model is loading. */
  | { state: 'installing' | 'starting' }
  /** adopted: it was already running, so SayType did not start it. phoneUrl: the address to type into the phone app. */
  | { state: 'running'; adopted: boolean; phoneUrl: string | null }
  | { state: 'failed'; reason: 'noPython' | 'noFolder' | 'crashed'; detail: string }

export type ShortcutProblem = 'invalid' | 'duplicate' | 'taken'

export const api = {
  platform: () => invoke<Platform>('platform'),
  settings: () => invoke<Settings>('get_settings'),
  /** Returns the settings as stored, after limits were applied. */
  saveSettings: (settings: Settings) => invoke<Settings>('save_settings', { settings }),

  history: () => invoke<HistoryEntry[]>('history'),
  deleteEntry: (id: number) => invoke<void>('delete_entry', { id }),
  clearHistory: () => invoke<void>('clear_history'),
  /** How many entries a shorter retention would delete now. */
  expiredCount: (retention: Retention) => invoke<number>('expired_count', { retention }),
  /** Transcribes the recording again. Rejects with an ErrorKind. */
  retryEntry: (id: number) => invoke<HistoryEntry>('retry_entry', { id }),
  /** The WAV file. */
  entryAudio: (id: number) => invoke<ArrayBuffer>('entry_audio', { id }),
  stats: (weeks: number) => invoke<{ stats: Stats; heat: HeatCell[] }>('stats', { weeks }),

  terms: () => invoke<Term[]>('terms'),
  /** false: blank or already in the dictionary. */
  addTerm: (term: string) => invoke<boolean>('add_term', { term }),
  renameTerm: (id: number, term: string) => invoke<boolean>('rename_term', { id, term }),
  deleteTerms: (ids: number[]) => invoke<void>('delete_terms', { ids }),

  addressProblem: (address: string) => invoke<'empty' | 'notHttp' | 'malformed' | null>('address_problem', { address }),
  checkServer: (server: ServerSettings) => invoke<ServerCheck>('check_server', { server }),
  localServer: () => invoke<LocalServer>('local_server'),
  /**
   * Runs the gateway on this PC. folder: an existing SayType `server` folder, or null to set up a new one.
   * Fills in settings.server (address, token, localFolder) and saves it, then reports through onLocalServer.
   */
  useLocalServer: (folder: string | null) => invoke<Settings>('use_local_server', { folder }),
  startLocalServer: () => invoke<void>('start_local_server'),
  /** Rejects when the gateway was adopted. */
  stopLocalServer: () => invoke<void>('stop_local_server'),
  openServerLog: () => invoke<void>('open_server_log'),
  /** A folder picker. null: cancelled. */
  pickServerFolder: () => invoke<string | null>('pick_server_folder'),
  /** Folders on this PC that already hold a SayType gateway. */
  foundServerFolders: () => invoke<string[]>('found_server_folders'),

  microphones: () => invoke<string[]>('microphones'),
  /** Sends onLevels until stopMicTest. Rejects with an ErrorKind. */
  startMicTest: () => invoke<void>('start_mic_test'),
  stopMicTest: () => invoke<void>('stop_mic_test'),
  openMicSettings: () => invoke<void>('open_mic_settings'),

  /** Checks one binding before it is saved. */
  shortcutProblem: (shortcuts: Shortcuts, field: keyof Shortcuts) => invoke<ShortcutProblem | null>('shortcut_problem', { shortcuts, field }),
  /** Turn shortcuts off while the user records a new one, then on again. */
  pauseShortcuts: (paused: boolean) => invoke<void>('pause_shortcuts', { paused }),

  /** Linux: whether SayType may type into other apps. */
  pastePermission: () => invoke<boolean>('paste_permission'),
  /** Linux: shows the system dialog. Resolves with the outcome. */
  requestPastePermission: () => invoke<boolean>('request_paste_permission'),

  /** 'edit' picks between editing the selection, editing the whole field and writing a draft. */
  start: (action: 'dictate' | 'edit' | 'translate', target?: string) => invoke<void>('start_session', { action, target: target ?? null }),
  /** Changes the language of a translation that is being recorded. */
  setTarget: (target: string) => invoke<void>('set_target', { target }),
  stop: () => invoke<void>('stop_session'),
  cancel: () => invoke<void>('cancel_session'),
  retry: () => invoke<void>('retry_session'),
  undo: () => invoke<void>('undo_insert'),
  session: () => invoke<Session>('session'),

  copy: (text: string) => invoke<void>('copy_text', { text }),
  /** Overlay window only: how much room its content needs, in CSS pixels. 0 hides the window. */
  fitOverlay: (width: number, height: number, place: boolean) => invoke<void>('fit_overlay', { width, height, place }),
  openMain: (page?: Page) => invoke<void>('open_main', { page: page ?? null }),
}

export type Page = 'home' | 'history' | 'dictionary' | 'server' | 'settings' | 'setup'

export const on = {
  settings: (f: (s: Settings) => void) => listen<Settings>('settings', (e) => f(e.payload)),
  /** History or the dictionary changed. Fetch again. */
  records: (f: () => void) => listen('records', () => f()),
  session: (f: (s: Session) => void) => listen<Session>('session', (e) => f(e.payload)),
  /** Five bar heights from 0 to 1, about 20 times a second while recording or testing the microphone. */
  levels: (f: (l: number[]) => void) => listen<number[]>('levels', (e) => f(e.payload)),
  notice: (f: (n: Notice) => void) => listen<Notice>('notice', (e) => f(e.payload)),
  localServer: (f: (s: LocalServer) => void) => listen<LocalServer>('local-server', (e) => f(e.payload)),
  navigate: (f: (p: Page) => void) => listen<Page>('navigate', (e) => f(e.payload)),
}
