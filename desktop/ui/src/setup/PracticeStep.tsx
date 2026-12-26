import { useEffect, useRef, useState } from 'react'
import { api, on, type VoiceMode } from '../api'
import { useEvent } from '../app/hooks'
import { useApp } from '../app/store'
import { serverState } from '../lib/homeCards'
import { canContinue, practiceOutcome, type PracticeStep } from '../lib/practice'
import { isBusy } from '../lib/session'
import type { Strings } from '../strings'
import { Button, NoticeCard, WithKeys } from '../ui/controls'
import { Icon, type IconName } from '../ui/icons'
import { StepLayout } from './StepLayout'

type Gesture = { icon: IconName; text: string }

const LESSONS = { practiceDictate: 'dictate', practiceEdit: 'edit', practiceSelection: 'selection', practiceTranslate: 'translate' } as const
const KEYS = { practiceDictate: 'dictate', practiceEdit: 'edit', practiceSelection: 'edit', practiceTranslate: 'translate' } as const

function gestures(step: PracticeStep, words: Strings['setup']['practice'], hold: boolean): Gesture[] {
  if (step === 'practiceSelection') {
    return [
      { icon: 'select', text: words.gestureSelect },
      { icon: 'edit', text: hold ? words.gestureHoldSpeak : words.gesturePressSpeak },
      { icon: 'check', text: words.gestureCheck },
    ]
  }
  return [
    { icon: 'keyboard', text: hold ? words.gestureHold : words.gesturePress },
    { icon: 'bars', text: words.gestureRead },
    { icon: 'check', text: hold ? words.gestureRelease : words.gesturePressAgain },
  ]
}

export function PracticeStepView({ step, onNext, onDone }: { step: PracticeStep; onNext: () => void; onDone: () => void }) {
  const { t, settings, platform, local, check, fail } = useApp()
  const words = t.setup.practice
  const lesson = words[LESSONS[step]]
  const [text, setText] = useState(lesson.start)
  const [voice, setVoice] = useState<VoiceMode | null>(null)
  const [busy, setBusy] = useState(false)
  const field = useRef<HTMLTextAreaElement>(null)
  const outcome = practiceOutcome(step, lesson.start, text, voice, busy)
  const needsLanguage = step === 'practiceTranslate' && settings.translationTargets.length === 0
  const { chip, card } = serverState(settings, local, check)
  const serverWaits = card !== null || chip === 'installing' || chip === 'starting'

  useEvent(on.session, (session) => {
    setBusy(isBusy(session))
    if (session.state === 'success') setVoice(session.mode)
  })

  const done = useRef(onDone)
  useEffect(() => {
    done.current = onDone
  })
  useEffect(() => {
    if (outcome === 'spoken') done.current()
  }, [outcome])

  // The text is pasted into whatever has the focus, so the field keeps it.
  useEffect(() => {
    const focus = () => field.current?.focus()
    focus()
    const end = field.current?.value.length ?? 0
    field.current?.setSelectionRange(end, end)
    window.addEventListener('focus', focus)
    return () => window.removeEventListener('focus', focus)
  }, [])

  // Nothing said here may land in the next step.
  const busyNow = useRef(busy)
  useEffect(() => {
    busyNow.current = busy
  })
  useEffect(() => () => {
    if (busyNow.current) api.cancel().catch(fail)
  }, [fail])

  function startOver() {
    setVoice(null)
    setText(lesson.start)
    field.current?.focus()
  }

  function selectPart() {
    const { start, part } = words.selection
    const from = text.indexOf(part) >= 0 ? text.indexOf(part) : start.indexOf(part)
    field.current?.focus()
    field.current?.setSelectionRange(from, from + part.length)
  }

  return (
    <StepLayout
      title={lesson.title}
      footer={
        <>
          <Button look="plain" large onClick={onNext}>{t.common.skip}</Button>
          <Button look="primary" large disabled={!canContinue(outcome)} onClick={onNext}>{t.common.continue}</Button>
        </>
      }
    >
      <ol className="gestures">
        {gestures(step, words, platform.canHold).map(({ icon, text: label }) => (
          <li key={label}>
            <span className="tile"><Icon name={icon} /></span>
            <span className="gesture-text"><WithKeys text={label} keyFor={KEYS[step]} /></span>
          </li>
        ))}
      </ol>
      {needsLanguage ? (
        <NoticeCard tone="warning" icon="translate" title={words.translate.noTargets} body={words.translate.noTargetsBody} />
      ) : (
        serverWaits && <NoticeCard tone="warning" icon="server" title={words.serverNotReady} body={words.serverNotReadyBody} />
      )}
      <blockquote>
        <span>{words.say}</span>
        <strong>{lesson.say}</strong>
      </blockquote>
      <div className="practice-field">
        <div className="practice-head">
          <label htmlFor="practice">{words.field}</label>
          {step === 'practiceSelection' && outcome === 'waiting' && <Button look="plain" icon="select" onClick={selectPart}>{words.selectForMe}</Button>}
          {text !== lesson.start && <Button look="plain" onClick={startOver}>{words.reset}</Button>}
        </div>
        <textarea
          id="practice"
          ref={field}
          rows={3}
          value={text}
          placeholder={words.placeholder}
          spellCheck={false}
          onChange={(e) => setText(e.target.value)}
          onBlur={(e) => {
            // A click on empty space takes the focus nowhere. Take it back.
            if (!e.relatedTarget && document.hasFocus()) field.current?.focus()
          }}
        />
        <p className={`outcome ${outcome}`} role="status">
          {outcome !== 'waiting' && (
            <>
              <Icon name={outcome === 'spoken' ? 'check' : 'info'} />
              {outcome === 'spoken' ? lesson.done : outcome === 'typed' ? words.typed : words.otherMode}
            </>
          )}
        </p>
      </div>
    </StepLayout>
  )
}
