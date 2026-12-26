import { useEffect, useRef, useState } from 'react'
import type { SetupStep } from '../api'
import { useApp } from '../app/store'
import { nextStep, previousStep, resumeStep, setupSteps } from '../lib/setupPlan'
import { Button, IconButton } from '../ui/controls'
import { PracticeStepView } from './PracticeStep'
import { MicrophoneStep, PermissionStep, PrivacyStep, ServerStep, ShortcutsStep, SummaryStep, TargetsStep } from './steps'

export function Setup({ startAt }: { startAt?: SetupStep }) {
  const { t, settings, platform, update, go } = useApp()
  const [step, setStep] = useState(() => startAt ?? resumeStep(settings.onboarding, platform))
  const steps = setupSteps(platform)
  const index = steps.indexOf(step)
  const previous = previousStep(step, platform)

  const setFlags = (change: (flags: typeof settings.onboarding) => typeof settings.onboarding) =>
    update((s) => ({ ...s, onboarding: change(s.onboarding) }))
  const pass = (passed: SetupStep) => (flags: typeof settings.onboarding) => ({ ...flags, passed: [...new Set([...flags.passed, passed])] })

  function advance() {
    void setFlags(pass(step))
    setStep(nextStep(step, platform))
  }

  async function finish() {
    if (await setFlags((flags) => ({ ...flags, finished: true }))) go('home')
  }

  // Practice steps put the focus in their field. Elsewhere a new step starts at its top, also for screen readers.
  const main = useRef<HTMLElement>(null)
  const first = useRef(true)
  useEffect(() => {
    if (!first.current && !step.startsWith('practice')) main.current?.focus()
    first.current = false
  }, [step])

  return (
    <div className="setup">
      <header>
        {previous ? <IconButton icon="back" label={t.common.back} onClick={() => setStep(previous)} /> : <span className="icon-button" />}
        <div className="progress" role="img" aria-label={t.setup.progress(index + 1, steps.length)}>
          {steps.map((name, i) => <i key={name} className={i === index ? 'now' : i < index ? 'past' : ''} />)}
        </div>
        {settings.onboarding.privacyAccepted ? <Button look="plain" onClick={() => go('home')}>{t.setup.leave}</Button> : <span />}
      </header>
      <main key={step} ref={main} tabIndex={-1}>
        {view()}
      </main>
    </div>
  )

  function view() {
    switch (step) {
      case 'privacy':
        return <PrivacyStep onAccept={() => { void setFlags((flags) => ({ ...flags, privacyAccepted: true })); advance() }} />
      case 'server':
        return <ServerStep onNext={advance} />
      case 'microphone':
        return <MicrophoneStep onNext={advance} />
      case 'permissions':
        return <PermissionStep onNext={advance} />
      case 'shortcuts':
        return <ShortcutsStep onNext={advance} />
      case 'targets':
        return <TargetsStep onNext={advance} />
      case 'summary':
        return <SummaryStep onFinish={() => void finish()} />
      default:
        return (
          <PracticeStepView
            step={step}
            onNext={advance}
            onDone={() => void setFlags((flags) => ({ ...flags, practiced: [...new Set([...flags.practiced, step])] }))}
          />
        )
    }
  }
}
