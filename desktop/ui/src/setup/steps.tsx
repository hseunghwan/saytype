import { useEffect, useState } from 'react'
import { api, on, type SetupStep } from '../api'
import { useEvent } from '../app/hooks'
import { useApp } from '../app/store'
import { isBusy } from '../lib/session'
import { LocalGateway } from '../pages/LocalGateway'
import { TargetsEditor } from '../pages/Languages'
import { MicSelect, MicTest } from '../pages/MicCheck'
import { RemoteFields, useRemoteForm } from '../pages/RemoteForm'
import { PlacePicker, usePlace } from '../pages/Server'
import { ShortcutEditor } from '../pages/ShortcutEditor'
import { Button, NoticeCard, Row, Steps, Tag, WithKeys } from '../ui/controls'
import { Icon, type IconName } from '../ui/icons'
import { Scene } from '../ui/Scene'
import { StepLayout } from './StepLayout'

interface StepProps { onNext: () => void }

export function PrivacyStep({ onAccept }: { onAccept: () => void }) {
  const { t, settings, platform } = useApp()
  const [agreed, setAgreed] = useState(settings.onboarding.privacyAccepted)
  const words = t.setup.privacy
  const here = settings.server.localFolder !== null
  return (
    <StepLayout
      title={words.title}
      body={words.body}
      footer={
        <>
          <label className="check consent">
            <input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} />
            {here ? words.consentLocal : words.consent}
          </label>
          <Button look="primary" large disabled={!agreed} onClick={onAccept}>{words.accept}</Button>
        </>
      }
    >
      <ol className="path">
        <Stop icon="computer" title={words.here} body={here ? words.hereLocalBody : words.hereBody} hop={here ? words.hopAnthropicLocal : words.hopPc} />
        {!here && <Stop icon="server" title={words.pc} body={platform.canRunServer ? words.pcMaybeLocalBody : words.pcBody} hop={words.hopAnthropic} />}
        <Stop icon="cloud" title={words.anthropic} body={words.anthropicBody} />
      </ol>
      <p className="note">{words.storage}</p>
    </StepLayout>
  )
}

function Stop({ icon, title, body, hop }: { icon: IconName; title: string; body: string; hop?: string }) {
  return (
    <li>
      <span className="tile"><Icon name={icon} /></span>
      <div>
        <strong>{title}</strong>
        <p>{body}</p>
        {hop && <p className="hop">{hop}</p>}
      </div>
    </li>
  )
}

export function ServerStep({ onNext }: StepProps) {
  const { t, settings, platform, local, check } = useApp()
  const [place, setPlace] = usePlace()
  const here = place === 'here'
  const words = t.setup.server
  const remote = useRemoteForm()
  const ready = here ? check?.kind === 'ready' && settings.server.localFolder !== null : remote.ready
  const waiting = here && (local.state === 'installing' || local.state === 'starting')
  return (
    <StepLayout
      title={platform.canRunServer ? words.title : words.remoteTitle}
      body={here || platform.canRunServer ? words.body : words.remoteBody}
      footer={
        <>
          <Button look="plain" large onClick={onNext}>{t.common.later}</Button>
          {waiting && <span className="note">{words.waiting}</span>}
          {here || ready ? (
            <Button look="primary" large disabled={!ready && !waiting} onClick={onNext}>{t.common.continue}</Button>
          ) : (
            <Button look="primary" large disabled={remote.busy} onClick={() => void remote.submit()}>{words.connect}</Button>
          )}
        </>
      }
    >
      {platform.canRunServer && <PlacePicker place={place} onChange={setPlace} />}
      {here ? <LocalGateway /> : (
        <>
          {platform.canRunServer && <p className="lead">{words.remoteBody}</p>}
          <RemoteFields form={remote} />
        </>
      )}
    </StepLayout>
  )
}

export function MicrophoneStep({ onNext }: StepProps) {
  const { t } = useApp()
  const [heard, setHeard] = useState(false)
  return (
    <StepLayout
      title={t.setup.mic.title}
      body={t.setup.mic.body}
      footer={
        <>
          <Button look="plain" large onClick={onNext}>{t.common.later}</Button>
          <Button look="primary" large disabled={!heard} onClick={onNext}>{t.common.continue}</Button>
        </>
      }
    >
      <Scene name="microphone" />
      <div className="rows">
        <Row icon="mic" id="setup-mic" title={t.settings.microphone}><MicSelect labelledBy="setup-mic" /></Row>
      </div>
      <MicTest onHeard={() => setHeard(true)} />
    </StepLayout>
  )
}

export function PermissionStep({ onNext }: StepProps) {
  const { t, fail } = useApp()
  const [allowed, setAllowed] = useState(false)
  const [state, setState] = useState<'idle' | 'waiting' | 'denied'>('idle')
  const words = t.setup.permissions

  useEffect(() => {
    api.pastePermission().then(setAllowed, fail)
  }, [fail])

  async function ask() {
    setState('waiting')
    try {
      const granted = await api.requestPastePermission()
      setAllowed(granted)
      setState(granted ? 'idle' : 'denied')
    } catch (e) {
      fail(e)
      setState('idle')
    }
  }

  return (
    <StepLayout
      title={words.title}
      body={words.body}
      footer={
        allowed ? (
          <Button look="primary" large onClick={onNext}>{t.common.continue}</Button>
        ) : (
          <>
            <Button look="plain" large onClick={onNext}>{t.common.later}</Button>
            <Button look="primary" large disabled={state === 'waiting'} onClick={() => void ask()}>{state === 'waiting' ? words.waiting : words.open}</Button>
          </>
        )
      }
    >
      <Scene name="permission" />
      {allowed ? <NoticeCard icon="check" title={words.granted} body={words.grantedBody} /> : <Steps items={[words.step1, words.step2, words.step3]} />}
      {!allowed && state === 'denied' && <div role="alert"><NoticeCard tone="warning" icon="keyboard" title={words.denied} body={words.deniedBody} /></div>}
    </StepLayout>
  )
}

export function ShortcutsStep({ onNext }: StepProps) {
  const { t, platform, fail } = useApp()
  const [tried, setTried] = useState<'no' | 'started' | 'done'>('no')
  const [live, setLive] = useState(false)
  const words = t.setup.shortcuts
  useEvent(on.session, (session) => {
    setLive(isBusy(session))
    if (session.state !== 'idle') setTried((old) => (old === 'no' ? 'started' : old))
    else setTried((old) => (old === 'started' ? 'done' : old))
  })
  // A shortcut can also answer with a notice alone, such as "pick a language first".
  useEvent(on.notice, () => setTried((old) => (old === 'no' ? 'done' : old)))

  return (
    <StepLayout
      title={words.title}
      body={words.body}
      footer={
        <Button
          look="primary"
          large
          onClick={() => {
            if (live) api.cancel().catch(fail)
            onNext()
          }}
        >
          {t.common.continue}
        </Button>
      }
    >
      <ShortcutEditor />
      <div className={`try ${tried}`} role="status">
        <h2>{words.try}</h2>
        <p>
          {tried === 'done' && <Icon name="check" />}
          <WithKeys text={tried === 'no' ? words.tryStart : tried === 'started' ? words.tryStop(platform.escCancels) : words.tryDone} />
        </p>
        <p className="note">{t.use.how(platform.canHold, platform.escCancels)}</p>
      </div>
    </StepLayout>
  )
}

export function TargetsStep({ onNext }: StepProps) {
  const { t, settings } = useApp()
  return (
    <StepLayout
      title={t.setup.targets.title}
      body={t.setup.targets.body}
      footer={
        <>
          <Button look="plain" large onClick={onNext}>{t.common.skip}</Button>
          <Button look="primary" large disabled={settings.translationTargets.length === 0} onClick={onNext}>{t.common.continue}</Button>
        </>
      }
    >
      <Scene name="translate" />
      <TargetsEditor />
    </StepLayout>
  )
}

export function SummaryStep({ onFinish }: { onFinish: () => void }) {
  const { t, settings, platform } = useApp()
  const words = t.setup.summary
  const hold = platform.canHold
  const items: { step: SetupStep; icon: IconName; title: string; body: string }[] = [
    { step: 'practiceDictate', icon: 'mic', title: t.use.dictate, body: words.dictate(hold) },
    { step: 'practiceEdit', icon: 'edit', title: t.use.edit, body: words.edit(hold) },
    { step: 'practiceSelection', icon: 'select', title: words.selectionTitle, body: words.selection(hold) },
    { step: 'practiceTranslate', icon: 'translate', title: t.use.translate, body: words.translate(hold) },
  ]
  return (
    <StepLayout title={words.title} body={words.body} footer={<Button look="primary" large onClick={onFinish}>{words.finish}</Button>}>
      <Scene name="dictate" />
      <div className="rows">
        {items.map(({ step, icon, title, body }) => (
          <Row key={step} icon={icon} title={title} note={<WithKeys text={body} />}>
            {settings.onboarding.practiced.includes(step) && <Tag icon="check">{words.practiced}</Tag>}
          </Row>
        ))}
      </div>
    </StepLayout>
  )
}
