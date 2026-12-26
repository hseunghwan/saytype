import { useEffect, useRef, useState } from 'react'
import { api, type HistoryEntry } from '../api'
import { useApp } from '../app/store'
import { clockText, dayText, timeText } from '../lib/format'
import { canRetry, entryText } from '../lib/history'
import { Button, IconButton, Spinner } from '../ui/controls'
import { ConfirmDelete } from '../ui/Dialog'
import { entryLook, ModeTag } from './History'

export function EntryPanel({ entry, onClose }: { entry: HistoryEntry; onClose: () => void }) {
  const { t, lang, retrying, retry, toast, fail } = useApp()
  const [confirming, setConfirming] = useState(false)
  const panel = useRef<HTMLElement>(null)
  const look = entryLook(entry, t)
  const busy = retrying.has(entry.id)
  const text = entryText(entry)

  useEffect(() => {
    const opener = document.activeElement
    panel.current?.focus()
    return () => {
      if (opener instanceof HTMLElement && opener.isConnected) opener.focus()
    }
  }, [])

  return (
    <aside ref={panel} className="panel" tabIndex={-1} aria-label={t.history.details} onKeyDown={(e) => e.key === 'Escape' && !confirming && onClose()}>
      <header>
        <ModeTag mode={entry.mode} />
        <span>
          <IconButton icon="delete" label={t.common.delete} onClick={() => setConfirming(true)} />
          <IconButton icon="close" label={t.common.close} onClick={onClose} />
        </span>
      </header>
      <div className="panel-scroll">
        <p className="note">{[dayText(new Date(entry.createdAt), lang), timeText(entry.createdAt, lang), entry.app].filter(Boolean).join(' · ')}</p>
        {look ? (
          <div>
            <h2>{look.title}</h2>
            <p className="lead">{look.body}</p>
          </div>
        ) : (
          <p className="panel-text">{text}</p>
        )}
        {entry.rawText.trim() && entry.refinedText.trim() && entry.rawText !== entry.refinedText && (
          <div className="raw">
            <h3>{t.history.raw}</h3>
            <p>{entry.rawText}</p>
          </div>
        )}
        {entry.audioPath !== null && <Player id={entry.id} durationMs={entry.durationMs} />}
      </div>
      {(!look || canRetry(entry)) && (
        <footer>
          {!look && <Button icon="copy" onClick={() => api.copy(text).then(() => toast(t.common.copied), fail)}>{t.common.copy}</Button>}
          {canRetry(entry) && (
            <Button icon={busy ? undefined : 'retry'} disabled={busy} onClick={() => retry(entry.id)}>
              {busy && <Spinner />}
              {busy ? t.history.retrying : t.history.retry}
            </Button>
          )}
        </footer>
      )}
      {confirming && (
        <ConfirmDelete
          title={t.history.deleteTitle}
          body={t.history.deleteBody}
          onConfirm={() => void api.deleteEntry(entry.id).then(onClose, fail)}
          onClose={() => setConfirming(false)}
        />
      )}
    </aside>
  )
}

function Player({ id, durationMs }: { id: number; durationMs: number }) {
  const { t, fail } = useApp()
  const audio = useRef<HTMLAudioElement>(null)
  const [url, setUrl] = useState<string | null>(null)
  const [broken, setBroken] = useState(false)
  const [playing, setPlaying] = useState(false)
  const [position, setPosition] = useState(0)
  const [length, setLength] = useState(durationMs / 1000)

  useEffect(() => {
    let made: string | null = null
    let gone = false
    api.entryAudio(id).then(
      (wav) => {
        if (gone) return
        made = URL.createObjectURL(new Blob([wav], { type: 'audio/wav' }))
        setUrl(made)
      },
      () => !gone && setBroken(true),
    )
    return () => {
      gone = true
      if (made) URL.revokeObjectURL(made)
    }
  }, [id])

  if (broken) return <p className="note">{t.history.audioFailed}</p>
  return (
    <div className="player">
      {url && (
        <audio
          ref={audio}
          src={url}
          onLoadedMetadata={(e) => Number.isFinite(e.currentTarget.duration) && setLength(e.currentTarget.duration)}
          onTimeUpdate={(e) => setPosition(e.currentTarget.currentTime)}
          onPlay={() => setPlaying(true)}
          onPause={() => setPlaying(false)}
          onEnded={() => setPosition(0)}
          onError={() => setBroken(true)}
        />
      )}
      <IconButton
        icon={playing ? 'pause' : 'play'}
        label={playing ? t.history.pause : t.history.play}
        disabled={!url}
        onClick={() => (playing ? audio.current?.pause() : audio.current?.play().catch(fail))}
      />
      <input
        type="range"
        aria-label={t.history.position}
        aria-valuetext={clockText(position * 1000)}
        min={0}
        max={length || 1}
        step={0.1}
        value={Math.min(position, length)}
        disabled={!url}
        onChange={(e) => {
          if (audio.current) audio.current.currentTime = Number(e.target.value)
          setPosition(Number(e.target.value))
        }}
      />
      <span className="note">{clockText((position || length) * 1000)}</span>
    </div>
  )
}
