import type { ErrorKind, Notice, Session, VoiceMode } from '../api'
import type { Lang, Strings } from '../strings'
import { languageName } from './languages'

/** Something is being recorded or written now. */
export const isBusy = ({ state }: Session) => state === 'starting' || state === 'recording' || state === 'processing'

export const LAST_MINUTE_MS = 60_000

/** The clock in the capsule: the time so far, or the time left once less than a minute remains. */
export function recordingClock(elapsedMs: number, limitMs: number): { ms: number; left: boolean } {
  const remaining = Math.max(0, limitMs - elapsedMs)
  // Rounded up, so that the last second reads 0:01 and not 0:00.
  return remaining <= LAST_MINUTE_MS ? { ms: Math.ceil(remaining / 1000) * 1000, left: true } : { ms: elapsedMs, left: false }
}

export function modeLabel(mode: VoiceMode, t: Strings, lang: Lang): string | null {
  switch (mode.kind) {
    case 'dictation':
      return null
    case 'translation':
      return t.overlay.modeTranslateTo(languageName(mode.target, lang))
    case 'rewrite':
      return mode.scope === 'all' ? t.overlay.modeEditAll : t.overlay.modeEditSelection
    case 'helpMeWrite':
      return t.overlay.modeWrite
  }
}

export function workingLabel(mode: VoiceMode, phase: 'transcribing' | 'thinking', { overlay }: Strings): string {
  if (phase === 'transcribing') return overlay.transcribing
  return { dictation: overlay.polishing, translation: overlay.translating, rewrite: overlay.editing, helpMeWrite: overlay.drafting }[mode.kind]
}

export function doneLabel(mode: VoiceMode, copied: boolean, { overlay }: Strings): string {
  if (copied) return overlay.copied
  return { dictation: overlay.inserted, helpMeWrite: overlay.inserted, translation: overlay.translated, rewrite: overlay.edited }[mode.kind]
}

export function noticeLabel(notice: Notice, { overlay }: Strings): string {
  return notice.kind === 'learned' ? overlay.learned(notice.words.join(', ')) : overlay[notice.kind]
}

/** Where the user can fix an error that trying again will not. */
export function errorPlace(error: ErrorKind): 'server' | 'microphone' | null {
  if (error === 'network' || error === 'auth' || error === 'timeout') return 'server'
  return error === 'permission' || error === 'audioFailed' ? 'microphone' : null
}
