import type { SetupStep, VoiceMode } from '../api'

export type PracticeStep = Extract<SetupStep, `practice${string}`>
export type Outcome = 'waiting' | 'typed' | 'spoken' | 'otherMode'

const EXPECTS: Record<PracticeStep, (mode: VoiceMode) => boolean> = {
  practiceDictate: (mode) => mode.kind === 'dictation',
  practiceEdit: (mode) => mode.kind === 'rewrite',
  practiceSelection: (mode) => mode.kind === 'rewrite' && mode.scope === 'selection',
  practiceTranslate: (mode) => mode.kind === 'translation',
}

/**
 * voice: the mode of the last session that succeeded since the field was reset.
 * busy: a session is running. Its text may land before its success is reported, and must not count as typed.
 */
export function practiceOutcome(step: PracticeStep, start: string, text: string, voice: VoiceMode | null, busy: boolean): Outcome {
  if (busy || text === start || text.trim() === '') return 'waiting'
  if (!voice) return 'typed'
  return EXPECTS[step](voice) ? 'spoken' : 'otherMode'
}

export const canContinue = (outcome: Outcome) => outcome === 'typed' || outcome === 'spoken'
