import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useRef, useState, type ReactNode, type RefObject } from 'react'
import { api, on, type Notice, type Session, type Settings } from '../api'
import { useEvent } from '../app/hooks'
import { clockText, errorText } from '../lib/format'
import { languageName } from '../lib/languages'
import { doneLabel, errorPlace, modeLabel, noticeLabel, recordingClock, workingLabel } from '../lib/session'
import { strings, uiLang, type Lang, type Strings } from '../strings'
import { Icon, VoiceMark } from '../ui/icons'

const NOTICE_MS = 5_000
/** Room around the capsule for its shadow, inside the window. */
const MARGIN = 12
/** Both borders of the capsule. */
const BORDERS = 3
/** A little longer than the capsule takes to change its size. */
const SETTLE_MS = 280

export function Overlay() {
  const [settings, setSettings] = useState<Settings | null>(null)
  const [session, setSession] = useState<Session>({ state: 'idle' })
  const [notice, setNotice] = useState<Notice | null>(null)
  const [failure, setFailure] = useState<string | null>(null)

  useEffect(() => {
    // The main window reports a failed start. Without settings this one stays hidden and tries again when they change.
    api.settings().then(setSettings, () => undefined)
    api.session().then(setSession, () => undefined)
  }, [])
  useEvent(on.settings, setSettings)
  useEvent(on.session, (next) => {
    // What went wrong with the last take has no place in the next one.
    if (next.state === 'starting') {
      setNotice(null)
      setFailure(null)
    }
    setSession(next)
  })
  useEvent(on.notice, setNotice)

  useExpiry(notice, useCallback(() => setNotice(null), []))
  useExpiry(failure, useCallback(() => setFailure(null), []))

  if (!settings) return null
  const lang = uiLang(settings)
  const t = strings(lang)
  const act = (call: Promise<void>, message?: string) => void call.catch((e: unknown) => setFailure(message ?? errorText(e, t).title))
  const content = face({ settings, session, notice, failure, t, lang, act, onDismissNotice: () => setNotice(null), onDismissFailure: () => setFailure(null) })
  return <Fitted lang={lang} starting={session.state === 'starting'}>{content}</Fitted>
}

function useExpiry(value: unknown, clear: () => void) {
  useEffect(() => {
    if (value === null) return
    const timer = setTimeout(clear, NOTICE_MS)
    return () => clearTimeout(timer)
  }, [value, clear])
}

/** Tells the window how large the bar is about to be. */
const FitContext = createContext<(width: number, height: number) => void>(() => undefined)

/** Shows the window while there is something in it, and keeps clicks beside the bar for the app below. */
function Fitted({ lang, starting, children }: { lang: Lang; starting: boolean; children: ReactNode }) {
  const area = useRef({ width: 0, height: 0 })
  const settle = useRef<ReturnType<typeof setTimeout>>(undefined)
  const place = useRef(false)
  const empty = children === null

  const send = useCallback((width: number, height: number) => {
    area.current = { width, height }
    // Nothing can be shown when the window fails. The next change tries again.
    api.fitOverlay(width, height, place.current).catch(() => undefined)
    place.current = false
  }, [])

  const fit = useCallback((width: number, height: number) => {
    const [w, h] = [width + 2 * MARGIN, height + 2 * MARGIN]
    clearTimeout(settle.current)
    // The area must hold the bar during the whole change, so it shrinks only when the bar has.
    send(Math.max(w, area.current.width), Math.max(h, area.current.height))
    settle.current = setTimeout(() => send(w, h), SETTLE_MS)
  }, [send])

  useLayoutEffect(() => {
    if (starting) place.current = true
  }, [starting])

  useEffect(() => {
    if (!empty) return
    clearTimeout(settle.current)
    send(0, 0)
  }, [empty, send])

  if (empty) return null
  return <FitContext value={fit}><div className="fitted" lang={lang}>{children}</div></FitContext>
}

/** The natural size of an element, reported before it is painted. */
function useSize(ref: RefObject<HTMLElement | null>, edge: number) {
  const fit = useContext(FitContext)
  const [size, setSize] = useState<{ width: number; height: number } | null>(null)
  useLayoutEffect(() => {
    const element = ref.current
    if (!element) return
    const measure = () => {
      const { offsetWidth: width, offsetHeight: height } = element
      setSize((old) => (old?.width === width && old.height === height ? old : { width, height }))
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(element)
    return () => observer.disconnect()
  }, [ref])
  useLayoutEffect(() => {
    if (size) fit(size.width + edge, size.height + edge)
  }, [size, edge, fit])
  return size
}

interface FaceProps {
  settings: Settings
  session: Session
  notice: Notice | null
  failure: string | null
  t: Strings
  lang: Lang
  act: (call: Promise<void>, message?: string) => void
  onDismissNotice: () => void
  onDismissFailure: () => void
}

function face({ settings, session, notice, failure, t, lang, act, onDismissNotice, onDismissFailure }: FaceProps): ReactNode {
  const words = t.overlay
  const cancel = <Round icon="close" label={words.cancel} onClick={() => act(api.cancel())} />

  if (session.state === 'starting') {
    return <Capsule>{cancel}<Bars live={false} /><Label dim>{words.starting}</Label></Capsule>
  }
  if (session.state === 'recording') {
    const { mode } = session
    const targets = settings.translationTargets
    const label = modeLabel(mode, t, lang)
    return (
      <Capsule tone="live">
        {cancel}
        <Bars live />
        {mode.kind === 'translation' && targets.length > 1 ? (
          <span className="targets" role="radiogroup" aria-label={words.modeTranslate}>
            {targets.map((code) => (
              <button key={code} type="button" role="radio" aria-checked={code === mode.target} onClick={() => act(api.setTarget(code))}>
                {languageName(code, lang)}
              </button>
            ))}
          </span>
        ) : (
          label && <Label>{label}</Label>
        )}
        <Clock elapsedMs={session.elapsedMs} limitMs={session.limitMs} t={t} />
        <Round icon="stop" label={words.stop} className="stop" onClick={() => act(api.stop())} />
      </Capsule>
    )
  }
  if (failure) {
    return <Capsule tone="error"><Alert /><Label>{failure}</Label><Round icon="close" label={words.dismiss} onClick={onDismissFailure} /></Capsule>
  }
  if (session.state === 'processing') {
    return (
      <Capsule working>
        {cancel}
        <span className="pulse"><VoiceMark size={20} /></span>
        <Label>{notice ? noticeLabel(notice, t) : workingLabel(session.mode, session.phase, t)}</Label>
      </Capsule>
    )
  }
  if (session.state === 'success') {
    const { mode, copied, canUndo } = session
    return (
      <Capsule>
        <Icon name="check" size={22} />
        <Label>{notice ? noticeLabel(notice, t) : doneLabel(mode, copied, t)}</Label>
        {canUndo && <Action onClick={() => act(api.undo(), words.undoFailed)}>{words.undo}</Action>}
      </Capsule>
    )
  }
  if (session.state === 'error') {
    const place = errorPlace(session.error)
    return (
      <Capsule tone="error">
        <Alert />
        <Label>{t.errors[session.error]}</Label>
        {session.canRetry && <Action onClick={() => act(api.retry())}>{words.retry}</Action>}
        {!session.canRetry && place === 'server' && <Action onClick={() => act(api.openMain('server'))}>{words.openApp}</Action>}
        {!session.canRetry && place === 'microphone' && <Action onClick={() => act(api.openMicSettings())}>{words.openMicSettings}</Action>}
        <Round icon="close" label={words.dismiss} onClick={() => act(api.cancel())} />
      </Capsule>
    )
  }
  if (notice) {
    return (
      <Capsule>
        <Icon name={notice.kind === 'learned' ? 'check' : 'info'} size={20} />
        <Label>{noticeLabel(notice, t)}</Label>
        {notice.kind === 'noTargets' && (
          <Action onClick={() => { onDismissNotice(); act(api.openMain('settings')) }}>{words.pickLanguage}</Action>
        )}
      </Capsule>
    )
  }
  if (!settings.floatingButton) return null
  return <Floating label={words.start} onClick={() => act(api.start('dictate'))} />
}

function Floating({ label, onClick }: { label: string; onClick: () => void }) {
  const button = useRef<HTMLButtonElement>(null)
  useSize(button, 0)
  return <button ref={button} type="button" className="floating" aria-label={label} onClick={onClick}><VoiceMark size={22} /></button>
}

/** Glides to the size of its new content instead of jumping there. */
function Capsule({ tone = '', working, children }: { tone?: 'live' | 'error' | ''; working?: boolean; children: ReactNode }) {
  const row = useRef<HTMLDivElement>(null)
  const size = useSize(row, BORDERS)
  return (
    <div className={`capsule ${tone} ${working ? 'working' : ''}`} style={size ?? undefined} role="status">
      <div className="row" ref={row}>{children}</div>
    </div>
  )
}

const Label = ({ dim, children }: { dim?: boolean; children: ReactNode }) => <span className={dim ? 'label dim' : 'label'}>{children}</span>
const Action = ({ onClick, children }: { onClick: () => void; children: ReactNode }) => <button type="button" className="action" onClick={onClick}>{children}</button>
const Alert = () => <span className="alert"><Icon name="warning" size={20} /></span>

function Round({ icon, label, className = '', onClick }: { icon: 'close' | 'stop'; label: string; className?: string; onClick: () => void }) {
  return <button type="button" className={`round ${className}`} aria-label={label} onClick={onClick}><Icon name={icon} size={18} /></button>
}

const BARS = 10

function Bars({ live }: { live: boolean }) {
  const [levels, setLevels] = useState<number[]>([])
  useEvent(on.levels, (next) => live && setLevels(next))
  const loudest = Math.max(0, ...levels)
  const middle = (BARS - 1) / 2
  return (
    <span className={live ? 'bars' : 'bars still'} aria-hidden="true">
      {Array.from({ length: BARS }, (_, i) => {
        const reach = Math.min(1, loudest * 0.9 + (levels[i % 5] ?? 0) * 0.5) * (1 - (Math.abs(i - middle) / middle) * 0.55)
        return <i key={i} style={{ transform: `scaleY(${Math.max(0.1, reach)})` }} />
      })}
    </span>
  )
}

function Clock({ elapsedMs, limitMs, t }: { elapsedMs: number; limitMs: number; t: Strings }) {
  const [now, setNow] = useState(elapsedMs)
  useEffect(() => {
    const from = performance.now() - elapsedMs
    setNow(elapsedMs)
    const timer = setInterval(() => setNow(performance.now() - from), 200)
    return () => clearInterval(timer)
  }, [elapsedMs])
  const { ms, left } = recordingClock(now, limitMs)
  // It changes every second, which a screen reader should not read out.
  return <span className={left ? 'clock left' : 'clock'} aria-live="off">{left ? t.overlay.left(clockText(ms)) : clockText(ms)}</span>
}
