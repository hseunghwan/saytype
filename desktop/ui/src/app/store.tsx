import { createContext, use, useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { api, on, type LocalServer, type Page, type Platform, type ServerCheck, type ServerSettings, type Settings } from '../api'
import { errorText } from '../lib/format'
import { strings, uiLang, type Lang, type Strings } from '../strings'
import { useEvent } from './hooks'

export interface Toast { id: number; title: string; detail?: string; bad: boolean }

interface App {
  t: Strings
  lang: Lang
  platform: Platform
  settings: Settings
  /** Saves a change. Resolves with false when it could not be saved, after telling the user. */
  update: (change: (settings: Settings) => Settings) => Promise<boolean>
  /** Takes settings that the Rust side has already stored. */
  adopt: (stored: Settings) => void
  local: LocalServer
  check: ServerCheck | null
  checking: boolean
  testServer: () => void
  toast: (title: string) => void
  fail: (error: unknown) => void
  retrying: ReadonlySet<number>
  retry: (id: number) => void
  go: (page: Page) => void
}

const AppContext = createContext<App | null>(null)

export function useApp(): App {
  const app = use(AppContext)
  if (!app) throw new Error('useApp needs AppProvider')
  return app
}

function useSettings(initial: Settings, fail: (error: unknown) => void) {
  const [settings, setSettings] = useState(initial)
  const latest = useRef(initial)
  const queue = useRef<Promise<unknown>>(Promise.resolve())

  const adopt = useCallback((stored: Settings) => {
    latest.current = stored
    setSettings(stored)
  }, [])

  // One save at a time, each built on the result of the one before, so quick changes do not undo each other.
  const update = useCallback(
    (change: (settings: Settings) => Settings) => {
      const saved = queue.current.then(async () => {
        const before = latest.current
        const next = change(before)
        setSettings(next)
        try {
          adopt(await api.saveSettings(next))
          return true
        } catch (error) {
          adopt(before)
          fail(error)
          return false
        }
      })
      queue.current = saved
      return saved
    },
    [adopt, fail],
  )

  useEvent(on.settings, adopt)
  return { settings, update, adopt }
}

const LOADING_POLL_MS = 4_000

function useServerCheck(server: ServerSettings, local: LocalServer, fail: (error: unknown) => void) {
  const [check, setCheck] = useState<ServerCheck | null>(null)
  const [checking, setChecking] = useState(false)
  const run = useRef(0)
  const latest = useRef(server)
  useEffect(() => {
    latest.current = server
  })

  const refresh = useCallback(() => {
    const mine = ++run.current
    if (!latest.current.baseUrl) {
      setCheck(null)
      return
    }
    setChecking(true)
    api
      .checkServer(latest.current)
      .then(
        (result) => mine === run.current && setCheck(result),
        (error: unknown) => mine === run.current && fail(error),
      )
      .finally(() => mine === run.current && setChecking(false))
  }, [fail])

  const key = [server.baseUrl, server.token, server.sttModel, server.llmModel].join('\n')
  useEffect(() => {
    setCheck(null)
    refresh()
  }, [key, refresh])

  const running = local.state === 'running'
  useEffect(() => {
    if (running) refresh()
  }, [running, refresh])

  useEffect(() => {
    window.addEventListener('focus', refresh)
    return () => window.removeEventListener('focus', refresh)
  }, [refresh])

  const loading = check?.kind === 'modelNotReady'
  useEffect(() => {
    if (!loading) return
    const timer = setInterval(refresh, LOADING_POLL_MS)
    return () => clearInterval(timer)
  }, [loading, refresh])

  return { check, checking, refresh }
}

export function AppProvider({ initial, platform, go, children }: { initial: Settings; platform: Platform; go: (page: Page) => void; children: ReactNode }) {
  const [toast, setToast] = useState<Toast | null>(null)
  const [local, setLocal] = useState<LocalServer>({ state: 'off' })
  const [retrying, setRetrying] = useState<ReadonlySet<number>>(new Set())
  const words = useRef(strings(uiLang(initial)))

  const show = useCallback((title: string, bad = false, detail?: string) => setToast((old) => ({ id: (old?.id ?? 0) + 1, title, detail, bad })), [])
  const fail = useCallback(
    (error: unknown) => {
      const { title, detail } = errorText(error, words.current)
      show(title, true, detail)
    },
    [show],
  )

  const { settings, update, adopt } = useSettings(initial, fail)
  const lang = uiLang(settings)
  const t = strings(lang)
  useEffect(() => {
    words.current = t
    document.documentElement.lang = lang
  }, [t, lang])

  useEffect(() => {
    if (platform.canRunServer) api.localServer().then(setLocal, fail)
  }, [platform, fail])
  useEvent(on.localServer, setLocal)

  const { check, checking, refresh } = useServerCheck(settings.server, local, fail)

  const retry = useCallback(
    (id: number) => {
      setRetrying((old) => new Set(old).add(id))
      api
        .retryEntry(id)
        .then((entry) => (entry.status === 'ok' ? show(words.current.history.retried) : fail(entry.status === 'silent' ? 'silent' : 'unknown')), (error: unknown) =>
          error === 'audioFailed' ? show(words.current.history.audioFailed, true) : fail(error),
        )
        .finally(() => setRetrying((old) => new Set([...old].filter((other) => other !== id))))
    },
    [fail, show],
  )

  const app = useMemo<App>(
    () => ({ t, lang, platform, settings, update, adopt, local, check, checking, testServer: refresh, toast: show, fail, retrying, retry, go }),
    [t, lang, platform, settings, update, adopt, local, check, checking, refresh, show, fail, retrying, retry, go],
  )
  return (
    <AppContext value={app}>
      {children}
      <ToastHost toast={toast} onDone={() => setToast(null)} />
    </AppContext>
  )
}

const TOAST_MS = 3_500
const BAD_TOAST_MS = 7_000

function ToastHost({ toast, onDone }: { toast: Toast | null; onDone: () => void }) {
  const done = useRef(onDone)
  useEffect(() => {
    done.current = onDone
  })
  useEffect(() => {
    if (!toast) return
    const timer = setTimeout(() => done.current(), toast.bad ? BAD_TOAST_MS : TOAST_MS)
    return () => clearTimeout(timer)
  }, [toast])
  return (
    <div className="toasts" role="status">
      {toast && (
        <div className="toast" key={toast.id}>
          <span>{toast.title}</span>
          {toast.detail && <small>{toast.detail}</small>}
        </div>
      )}
    </div>
  )
}
