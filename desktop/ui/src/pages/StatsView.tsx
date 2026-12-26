import { useState, type KeyboardEvent } from 'react'
import { api, on, type HeatCell, type Stats } from '../api'
import { useEvent, useLoaded } from '../app/hooks'
import { useApp } from '../app/store'
import { dayText, durationText, localDate } from '../lib/format'
import { LoadFailed } from '../ui/LoadFailed'

const WEEKS = 26
const loadStats = () => api.stats(WEEKS)

export function StatsView() {
  const { t, lang } = useApp()
  const { data, error, reload } = useLoaded(loadStats)
  useEvent<void>(on.records, reload)
  if (!data) return error === undefined ? <div className="stats" /> : <LoadFailed error={error} onRetry={reload} />

  const { stats, heat } = data
  const number = (value: number) => new Intl.NumberFormat(lang).format(value)
  return (
    <div className="stats">
      <div className="stats-numbers">
        <p className="stats-words">
          <strong>{number(stats.words)}</strong>
          <span>{t.stats.words(stats.words)}</span>
        </p>
        {stats.words === 0 ? (
          <p className="lead">{t.stats.empty}</p>
        ) : (
          <dl className="metrics">
            <Metric label={t.stats.saved} value={durationText(stats.timeSavedMs, t)} />
            <Metric label={t.stats.speed} value={t.stats.wpm(number(stats.wordsPerMinute))} />
            <Metric label={t.stats.spoken} value={durationText(stats.dictationMs, t)} />
          </dl>
        )}
      </div>
      <Heatmap cells={heat} stats={stats} />
    </div>
  )
}

const Metric = ({ label, value }: { label: string; value: string }) => (
  <div>
    <dt>{label}</dt>
    <dd>{value}</dd>
  </div>
)

const STEPS: Partial<Record<string, number>> = { ArrowLeft: -7, ArrowRight: 7, ArrowUp: -1, ArrowDown: 1 }

function Heatmap({ cells, stats }: { cells: HeatCell[]; stats: Stats }) {
  const { t, lang } = useApp()
  const [picked, setPicked] = useState<number | null>(null)
  const cell = picked === null ? undefined : cells[picked]

  function onKeyDown(e: KeyboardEvent) {
    const step = STEPS[e.key]
    if (step === undefined) return
    e.preventDefault()
    setPicked((old) => (old === null ? cells.length - 1 : cells[old + step] ? old + step : old))
  }

  return (
    <div className="heat">
      <div
        className="heat-grid"
        role="img"
        tabIndex={0}
        aria-label={t.stats.heatSummary(stats.activeDays, stats.currentStreak, stats.longestStreak)}
        onKeyDown={onKeyDown}
        onBlur={() => setPicked(null)}
        onMouseLeave={() => setPicked(null)}
      >
        {monthLabels(cells, lang).map(({ week, text }) => <span key={week} style={{ gridColumn: week + 1 }}>{text}</span>)}
        {cells.map(({ date, level }, i) => (
          <i
            key={date}
            data-level={level}
            className={i === picked ? 'picked' : undefined}
            style={{ gridColumn: Math.floor(i / 7) + 1, gridRow: (i % 7) + 2 }}
            onMouseEnter={() => setPicked(i)}
          />
        ))}
      </div>
      <div className="heat-foot">
        <span aria-live="polite">{cell && `${dayText(localDate(cell.date), lang)}: ${t.stats.takes(cell.count)}`}</span>
        <span className="heat-scale" aria-hidden="true">
          {t.stats.less}
          {[0, 1, 2, 3, 4].map((level) => <i key={level} data-level={level} />)}
          {t.stats.more}
        </span>
      </div>
      <dl className="metrics">
        <Metric label={t.stats.active} value={t.stats.days(stats.activeDays)} />
        <Metric label={t.stats.current} value={t.stats.days(stats.currentStreak)} />
        <Metric label={t.stats.longest} value={t.stats.days(stats.longestStreak)} />
      </dl>
    </div>
  )
}

/** A label over the week that holds the first of a month, and over the first week if there is room for it. */
function monthLabels(cells: HeatCell[], lang: string) {
  const format = new Intl.DateTimeFormat(lang, { month: 'short' })
  const labels: { week: number; text: string }[] = []
  cells.forEach(({ date }, i) => {
    if (i === 0 || date.endsWith('-01')) labels.push({ week: Math.floor(i / 7), text: format.format(localDate(date)) })
  })
  return labels.filter(({ week }, i) => {
    const next = labels[i + 1]
    return !(i === 0 && next && next.week < 3) && week < WEEKS - 1
  })
}
