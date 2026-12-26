import { useEffect, useRef, useState } from 'react'
import { api, on } from '../api'
import { useEvent, useLoaded } from '../app/hooks'
import { useApp } from '../app/store'
import { Button, Levels, NoticeCard, Select } from '../ui/controls'

/** Loud enough that it cannot be the noise of a quiet room. */
const HEARD_LEVEL = 0.35

export function MicSelect({ labelledBy }: { labelledBy: string }) {
  const { t, settings, update, fail } = useApp()
  const { data: names, error } = useLoaded(api.microphones)
  useEffect(() => {
    if (error !== undefined) fail(error)
  }, [error, fail])
  const chosen = settings.microphone
  const gone = chosen !== null && names !== undefined && !names.includes(chosen)
  return (
    <Select
      aria-labelledby={labelledBy}
      value={chosen ?? ''}
      onChange={(e) => {
        const microphone = e.target.value || null
        void update((s) => ({ ...s, microphone }))
      }}
    >
      <option value="">{t.settings.microphoneDefault}</option>
      {(names ?? (chosen ? [chosen] : [])).map((name) => <option key={name} value={name}>{name}</option>)}
      {gone && <option value={chosen}>{t.settings.microphoneGone(chosen)}</option>}
    </Select>
  )
}

export function MicTest({ onHeard }: { onHeard?: () => void }) {
  const { t, settings, fail } = useApp()
  const [running, setRunning] = useState(false)
  const [levels, setLevels] = useState<number[]>([])
  const [heard, setHeard] = useState(false)
  const [problem, setProblem] = useState<'none' | 'blocked' | 'failed' | null>(null)
  const live = useRef(false)

  useEvent(on.levels, (values) => {
    if (!live.current) return
    setLevels(values)
    if (!heard && Math.max(...values) >= HEARD_LEVEL) {
      setHeard(true)
      onHeard?.()
    }
  })

  async function start() {
    setProblem(null)
    setHeard(false)
    setLevels([])
    live.current = true
    setRunning(true)
    try {
      await api.startMicTest()
      // The page may have closed while the microphone was opening.
      if (!live.current) await api.stopMicTest()
    } catch (e) {
      live.current = false
      setRunning(false)
      const names = await api.microphones().catch(() => null)
      setProblem(e === 'permission' ? 'blocked' : names?.length === 0 ? 'none' : 'failed')
    }
  }

  function stop() {
    if (!live.current) return
    live.current = false
    setRunning(false)
    api.stopMicTest().catch(fail)
  }

  // Leaving the page, or choosing another microphone, ends the test.
  const stopLatest = useRef(stop)
  useEffect(() => {
    stopLatest.current = stop
  })
  useEffect(() => () => stopLatest.current(), [settings.microphone])

  return (
    <div className="mic-test">
      <div className="mic-line">
        <Button icon={running ? 'stop' : 'mic'} onClick={running ? stop : () => void start()}>{running ? t.mic.stop : t.mic.test}</Button>
        {running && <Levels levels={levels} />}
        <span className="note" role="status">{heard ? t.mic.heard : running && t.mic.speak}</span>
      </div>
      {problem === 'none' && <NoticeCard tone="warning" icon="micOff" title={t.mic.none} body={t.mic.noneBody} />}
      {problem === 'failed' && <NoticeCard tone="warning" icon="micOff" title={t.mic.failed} body={t.mic.failedBody} />}
      {problem === 'blocked' && (
        <NoticeCard tone="warning" icon="micOff" title={t.mic.blocked} body={t.mic.blockedBody}>
          <Button onClick={() => api.openMicSettings().catch(fail)}>{t.mic.openSettings}</Button>
        </NoticeCard>
      )}
    </div>
  )
}
