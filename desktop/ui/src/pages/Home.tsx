import { useEffect, useState } from 'react'
import { api, type Shortcuts } from '../api'
import { useLasting } from '../app/hooks'
import { useApp } from '../app/store'
import { homeCards, serverState, type HomeCard } from '../lib/homeCards'
import { languageName } from '../lib/languages'
import { Button, Keys, NoticeCard, RowButton, Section, Spinner, Steps } from '../ui/controls'
import { Dialog } from '../ui/Dialog'
import { Icon, type IconName } from '../ui/icons'
import { Scene, type SceneName } from '../ui/Scene'
import { StatsView } from './StatsView'

type TopicName = 'dictate' | 'translate' | 'edit' | 'compose' | 'button'
const TOPICS: { name: TopicName; icon: IconName; scene: SceneName }[] = [
  { name: 'dictate', icon: 'mic', scene: 'dictate' },
  { name: 'translate', icon: 'translate', scene: 'translate' },
  { name: 'edit', icon: 'edit', scene: 'edit' },
  { name: 'compose', icon: 'compose', scene: 'compose' },
  { name: 'button', icon: 'bubble', scene: 'button' },
]

const FIELDS = ['dictate', 'edit', 'translate'] as const

export function Home() {
  const { t, settings, local, check, platform, go, fail } = useApp()
  const [mayPaste, setMayPaste] = useState(true)
  const [topic, setTopic] = useState<TopicName | null>(null)

  const [taken, setTaken] = useState<(keyof Shortcuts)[]>([])

  useEffect(() => {
    if (platform.needsPastePermission) api.pastePermission().then(setMayPaste, fail)
  }, [platform, fail])

  // A program that started earlier may have taken a shortcut since it was chosen.
  const { shortcuts } = settings
  useEffect(() => {
    let gone = false
    Promise.all(FIELDS.map((field) => api.shortcutProblem(shortcuts, field))).then(
      (problems) => !gone && setTaken(FIELDS.filter((_, i) => problems[i] === 'taken')),
      (error: unknown) => !gone && fail(error),
    )
    return () => void (gone = true)
  }, [shortcuts, fail])

  const cards = homeCards(settings, { local, check, mayPaste, taken })
  const shown = TOPICS.find(({ name }) => name === topic)
  return (
    <div className="page">
      <header className="page-head">
        <h1>{t.nav.home}</h1>
        <ServerChip />
      </header>
      {cards.length > 0 && (
        <div className="stack">
          {cards.map((card) => <Card key={card.kind} card={card} onPasteAnswer={setMayPaste} />)}
        </div>
      )}
      <Section title={t.shortcuts.title} action={<Button look="plain" onClick={() => go('settings')}>{t.home.change}</Button>}>
        <ShortcutsGlance />
      </Section>
      <Section title={t.stats.title}>
        <StatsView />
      </Section>
      <Section title={t.home.howItWorks}>
        <div className="rows">
          {TOPICS.map(({ name, icon }) => (
            <RowButton key={name} icon={icon} title={t.topics[name].title} note={t.topics[name].summary} onClick={() => setTopic(name)} />
          ))}
        </div>
      </Section>
      {shown && (
        <Dialog title={t.topics[shown.name].title} onClose={() => setTopic(null)}>
          <p className="lead">{t.topics[shown.name].summary}</p>
          <Scene name={shown.scene} />
          <Steps items={t.topics[shown.name].steps(platform.canHold)} />
        </Dialog>
      )}
    </div>
  )
}

function ServerChip() {
  const { t, settings, local, check, go } = useApp()
  const { chip } = serverState(settings, local, check)
  const slow = useLasting(chip === 'checking')
  if (!chip || (chip === 'checking' && !slow)) return null
  const text = chip === 'ready' ? (settings.server.localFolder === null ? t.home.ready : t.home.readyLocal) : t.home[chip]
  return (
    <button type="button" className="chip" onClick={() => go('server')}>
      {chip === 'ready' ? <Icon name="check" size={18} /> : <Spinner />}
      {text}
    </button>
  )
}

function Card({ card, onPasteAnswer }: { card: HomeCard; onPasteAnswer: (allowed: boolean) => void }) {
  const { t, settings, platform, go, fail, testServer } = useApp()
  const toServer = <Button look="plain" onClick={() => go('server')}>{t.home.serverAction}</Button>
  const start = <Button onClick={() => api.startLocalServer().catch(fail)}>{t.home.startLocal}</Button>
  const openLog = <Button look="plain" onClick={() => api.openServerLog().catch(fail)}>{t.home.openLog}</Button>
  switch (card.kind) {
    case 'setup':
      return (
        <NoticeCard icon="info" title={t.home.setup} body={t.home.setupBody}>
          <Button look="primary" onClick={() => go('setup')}>{t.home.setupAction}</Button>
        </NoticeCard>
      )
    case 'noServer':
      return (
        <NoticeCard tone="warning" icon="server" title={t.home.noServer} body={platform.canRunServer ? t.home.noServerBody : t.home.noServerBodyRemote}>
          <Button onClick={() => go('server')}>{t.home.serverAction}</Button>
        </NoticeCard>
      )
    case 'localOff':
      return <NoticeCard tone="warning" icon="server" title={t.home.localOff} body={t.home.localOffBody}>{start}{toServer}</NoticeCard>
    case 'localFailed': {
      const { title, body } = t.server.local.failed[card.failure.reason]
      const noFolder = card.failure.reason === 'noFolder'
      return (
        <NoticeCard tone="error" icon="server" title={title} body={body}>
          {noFolder ? <Button onClick={() => go('server')}>{t.home.serverAction}</Button> : <>{start}{openLog}</>}
        </NoticeCard>
      )
    }
    case 'server': {
      const unreachable = card.problem === 'unreachable'
      const { title, body } = unreachable && settings.server.localFolder !== null ? t.server.unreachableLocal : t.server.problems[card.problem]
      return (
        <NoticeCard tone="error" icon="server" title={title} body={body}>
          {unreachable && <Button onClick={testServer}>{t.common.tryAgain}</Button>}
          {unreachable ? toServer : <Button onClick={() => go('server')}>{t.home.serverAction}</Button>}
        </NoticeCard>
      )
    }
    case 'taken':
      return (
        <NoticeCard tone="warning" icon="keyboard" title={t.home.taken(card.fields.map((field) => t.use[field]).join(', '))} body={t.home.takenBody}>
          <Button onClick={() => go('settings')}>{t.home.takenAction}</Button>
        </NoticeCard>
      )
    case 'paste':
      return (
        <NoticeCard tone="warning" icon="keyboard" title={t.home.paste} body={t.home.pasteBody}>
          <Button onClick={() => api.requestPastePermission().then(onPasteAnswer, fail)}>{t.home.pasteAction}</Button>
        </NoticeCard>
      )
  }
}

function ShortcutsGlance() {
  const { t, lang, settings, platform } = useApp()
  const targets = settings.translationTargets.map((code) => languageName(code, lang)).join(', ')
  const items = [
    { key: 'dictate', icon: 'mic', title: t.use.dictate, note: t.use.dictateBody },
    { key: 'edit', icon: 'edit', title: t.use.edit, note: t.use.editBody },
    { key: 'translate', icon: 'translate', title: t.use.translate, note: targets || t.use.translateNone },
  ] as const
  return (
    <div className="glance">
      {items.map(({ key, icon, title, note }) => (
        <div className="glance-row" key={key}>
          <Icon name={icon} />
          <div className="row-text">
            <span className="row-title">{title}</span>
            <span className="note">{note}</span>
          </div>
          <Keys shortcut={settings.shortcuts[key]} />
        </div>
      ))}
      <p className="note glance-how">{t.use.how(platform.canHold, platform.escCancels)}</p>
    </div>
  )
}
