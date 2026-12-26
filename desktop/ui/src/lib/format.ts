import type { ErrorKind, VoiceMode } from '../api'
import type { Lang, Strings } from '../strings'
import { languageName } from './languages'

export function durationText(ms: number, t: Strings): string {
  const seconds = Math.floor(ms / 1000)
  const minutes = Math.floor(seconds / 60)
  const hours = Math.floor(minutes / 60)
  if (minutes === 0) return t.duration.seconds(seconds)
  if (hours === 0) return t.duration.minutes(minutes)
  return minutes % 60 === 0 ? t.duration.hours(hours) : t.duration.hoursMinutes(hours, minutes % 60)
}

export function clockText(ms: number): string {
  const seconds = Math.max(0, Math.floor(ms / 1000))
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

export function dayText(date: Date, lang: Lang, now = new Date()): string {
  const format: Intl.DateTimeFormatOptions =
    date.getFullYear() === now.getFullYear()
      ? { month: 'short', day: 'numeric', weekday: 'short' }
      : { year: 'numeric', month: 'short', day: 'numeric' }
  return new Intl.DateTimeFormat(lang, format).format(date)
}

export const timeText = (epochMs: number, lang: Lang) => new Intl.DateTimeFormat(lang, { hour: 'numeric', minute: '2-digit' }).format(epochMs)

/** YYYY-MM-DD as local midnight. `new Date(text)` would read it as UTC. */
export function localDate(text: string): Date {
  const [year = 0, month = 1, day = 1] = text.split('-').map(Number)
  return new Date(year, month - 1, day)
}

export function modeText(mode: VoiceMode, t: Strings, lang: Lang): string {
  return mode.kind === 'translation' ? t.mode.translation(languageName(mode.target, lang)) : t.mode[mode.kind]
}

const isErrorKind = (error: unknown, t: Strings): error is ErrorKind => typeof error === 'string' && Object.hasOwn(t.errors, error)

/** The reason a call was rejected: an ErrorKind, or text from the Rust side that is shown as it is. */
export function errorText(error: unknown, t: Strings): { title: string; detail?: string } {
  if (isErrorKind(error, t)) return { title: t.errors[error] }
  const detail = error instanceof Error ? error.message : typeof error === 'string' ? error : undefined
  return { title: t.errors.unknown, detail }
}
