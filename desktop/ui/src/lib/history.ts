import type { HistoryEntry } from '../api'

export interface HistoryDay { key: string; label: 'today' | 'yesterday' | 'date'; date: Date; entries: HistoryEntry[] }

export const entryText = (entry: HistoryEntry) => entry.refinedText || entry.rawText

/** An edit needs the field it changed, so only the other modes can run again from the recording. */
export const canRetry = (entry: HistoryEntry) => entry.audioPath !== null && entry.mode.kind !== 'rewrite'

const dayKey = (date: Date) => `${date.getFullYear()}-${date.getMonth() + 1}-${date.getDate()}`

export function groupByDay(entries: HistoryEntry[], now: Date): HistoryDay[] {
  const today = dayKey(now)
  const yesterday = dayKey(new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1))
  const days = new Map<string, HistoryDay>()
  for (const entry of entries.toSorted((a, b) => b.createdAt - a.createdAt)) {
    const date = new Date(entry.createdAt)
    const key = dayKey(date)
    const day = days.get(key)
    if (day) day.entries.push(entry)
    else days.set(key, { key, label: key === today ? 'today' : key === yesterday ? 'yesterday' : 'date', date, entries: [entry] })
  }
  return [...days.values()]
}

export function searchEntries(entries: HistoryEntry[], query: string): HistoryEntry[] {
  const needle = query.trim().toLowerCase()
  if (!needle) return entries
  return entries.filter((e) => [e.refinedText, e.rawText, e.app ?? ''].some((text) => text.toLowerCase().includes(needle)))
}
