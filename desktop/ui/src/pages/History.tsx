import { useMemo, useState } from 'react'
import { api, on, type HistoryEntry, type Retention } from '../api'
import { useEvent, useLoaded } from '../app/hooks'
import { useApp } from '../app/store'
import { dayText, durationText, modeText, timeText } from '../lib/format'
import { canRetry, entryText, groupByDay, searchEntries } from '../lib/history'
import { EmptyState, IconButton, Row, SearchField, Select, Spinner, Tag, type Tone } from '../ui/controls'
import { ConfirmDelete } from '../ui/Dialog'
import { Icon, type IconName } from '../ui/icons'
import { LoadFailed } from '../ui/LoadFailed'
import type { Strings } from '../strings'
import { EntryPanel } from './EntryPanel'

const RETENTIONS: Retention[] = ['never', 'day', 'week', 'month', 'year', 'forever']

export function History() {
  const { t, lang, settings, update, fail } = useApp()
  const { data: entries, error, reload } = useLoaded(api.history)
  useEvent<void>(on.records, reload)
  const [query, setQuery] = useState('')
  const [openId, setOpenId] = useState<number | null>(null)
  const [pending, setPending] = useState<{ choice: Retention; count: number } | null>(null)
  const [clearing, setClearing] = useState(false)
  const days = useMemo(() => groupByDay(searchEntries(entries ?? [], query), new Date()), [entries, query])
  const open = entries?.find((entry) => entry.id === openId)

  const keep = (retention: Retention) => update((s) => ({ ...s, retention }))

  async function chooseRetention(choice: Retention) {
    try {
      const count = await api.expiredCount(choice)
      if (count > 0) setPending({ choice, count })
      else await keep(choice)
    } catch (e) {
      fail(e)
    }
  }

  return (
    <div className={open ? 'split open' : 'split'}>
      <div className="split-list">
        <div className="page">
          <header className="page-head">
            <h1>{t.nav.history}</h1>
            {!!entries?.length && <IconButton icon="delete" label={t.history.deleteAll} onClick={() => setClearing(true)} />}
          </header>
          <div className="rows">
            <Row id="keep-history" title={t.history.keep} note={t.history.keepNote}>
              <Select aria-labelledby="keep-history" value={settings.retention} onChange={(e) => void chooseRetention(e.target.value as Retention)}>
                {RETENTIONS.map((choice) => <option key={choice} value={choice}>{t.history.retention[choice]}</option>)}
              </Select>
            </Row>
          </div>
          {error !== undefined && <LoadFailed error={error} onRetry={reload} />}
          {!!entries?.length && <SearchField value={query} onChange={setQuery} label={t.history.search} />}
          {entries?.length === 0 &&
            (settings.retention === 'never' ? (
              <EmptyState icon="history" title={t.history.off} body={t.history.offBody} />
            ) : (
              <EmptyState icon="bars" title={t.history.empty} body={t.history.emptyBody} />
            ))}
          {!!entries?.length && days.length === 0 && <EmptyState icon="search" title={t.dictionary.noMatch(query.trim())} body={t.dictionary.noMatchBody} />}
          {days.map((day) => (
            <section key={day.key} className="day">
              <h2>{day.label === 'date' ? dayText(day.date, lang) : t.common[day.label]}</h2>
              <ul className="rows">
                {day.entries.map((entry) => (
                  <EntryRow key={entry.id} entry={entry} open={entry.id === openId} onOpen={() => setOpenId(entry.id === openId ? null : entry.id)} />
                ))}
              </ul>
            </section>
          ))}
        </div>
      </div>
      {open && <EntryPanel key={open.id} entry={open} onClose={() => setOpenId(null)} />}
      {pending && (
        <ConfirmDelete
          title={pending.choice === 'never' ? t.history.offTitle : t.history.confirmTitle}
          body={t.history.confirmBody(pending.count)}
          onConfirm={() => void keep(pending.choice)}
          onClose={() => setPending(null)}
        />
      )}
      {clearing && (
        <ConfirmDelete
          title={t.history.deleteAllTitle}
          body={t.history.confirmBody(entries?.length ?? 0)}
          onConfirm={() => void api.clearHistory().then(reload, fail)}
          onClose={() => setClearing(false)}
        />
      )}
    </div>
  )
}

const MODE_ICONS: Record<HistoryEntry['mode']['kind'], IconName> = { dictation: 'mic', translation: 'translate', rewrite: 'edit', helpMeWrite: 'compose' }

export function ModeTag({ mode }: Pick<HistoryEntry, 'mode'>) {
  const { t, lang } = useApp()
  return <Tag icon={MODE_ICONS[mode.kind]}>{modeText(mode, t, lang)}</Tag>
}

/** How an entry without text looks. null: it has text. */
export function entryLook(entry: HistoryEntry, t: Strings): { icon: IconName; tone: Tone; title: string; body: string } | null {
  if (entry.status === 'ok') return null
  const looks = {
    silent: { icon: 'micOff', tone: 'neutral', title: t.history.silent, body: t.history.silentBody },
    cancelled: { icon: 'close', tone: 'neutral', title: t.history.cancelled, body: t.history.cancelledBody },
    failed: { icon: 'warning', tone: 'error', title: t.history.failed, body: t.history.failedBody },
  } as const
  const look = looks[entry.status]
  if (entry.audioPath === null) return { ...look, body: t.history.noAudio }
  return entry.status !== 'silent' && !canRetry(entry) ? { ...look, body: t.history.editBody } : look
}

function EntryRow({ entry, open, onOpen }: { entry: HistoryEntry; open: boolean; onOpen: () => void }) {
  const { t, lang, retrying, retry, toast, fail } = useApp()
  const look = entryLook(entry, t)
  return (
    <li className={open ? 'entry open' : 'entry'}>
      <button type="button" className="entry-main" aria-expanded={open} onClick={onOpen}>
        {look && <span className={look.tone}><Icon name={look.icon} /></span>}
        <span className="row-text">
          <span className="entry-text">{look ? look.title : entryText(entry)}</span>
          <span className="entry-meta">
            <span>{timeText(entry.createdAt, lang)}</span>
            {entry.durationMs > 0 && <span>{durationText(entry.durationMs, t)}</span>}
            {entry.app && <span>{entry.app}</span>}
            {entry.mode.kind !== 'dictation' && <ModeTag mode={entry.mode} />}
          </span>
        </span>
      </button>
      {retrying.has(entry.id) ? (
        <span className="icon-button"><Spinner /></span>
      ) : !look ? (
        <IconButton icon="copy" label={t.common.copy} onClick={() => api.copy(entryText(entry)).then(() => toast(t.common.copied), fail)} />
      ) : (
        canRetry(entry) && <IconButton icon="retry" label={t.history.retry} onClick={() => retry(entry.id)} />
      )}
    </li>
  )
}
