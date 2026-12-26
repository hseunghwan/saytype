import type { LocalServer, ServerCheck, Settings, Shortcuts } from '../api'

type LocalFailure = Extract<LocalServer, { state: 'failed' }>
type ServerProblem = Exclude<ServerCheck, { kind: 'ready' }>['kind']

export type HomeCard =
  | { kind: 'setup' }
  | { kind: 'noServer' }
  | { kind: 'localOff' }
  | { kind: 'localFailed'; failure: LocalFailure }
  | { kind: 'server'; problem: ServerProblem }
  | { kind: 'paste' }
  | { kind: 'taken'; fields: (keyof Shortcuts)[] }

export type ServerChip = 'ready' | 'checking' | 'installing' | 'starting' | null

/** What the server is doing now, or the one thing that is wrong with it. */
export function serverState(settings: Settings, local: LocalServer, check: ServerCheck | null): { chip: ServerChip; card: HomeCard | null } {
  if (settings.server.localFolder !== null) {
    switch (local.state) {
      case 'installing':
      case 'starting':
        return { chip: local.state, card: null }
      case 'failed':
        return { chip: null, card: { kind: 'localFailed', failure: local } }
      case 'off':
        return { chip: null, card: { kind: 'localOff' } }
      case 'running':
        break
    }
  }
  if (!settings.server.baseUrl) return { chip: null, card: { kind: 'noServer' } }
  if (!check) return { chip: 'checking', card: null }
  return check.kind === 'ready' ? { chip: 'ready', card: null } : { chip: null, card: { kind: 'server', problem: check.kind } }
}

interface Found { local: LocalServer; check: ServerCheck | null; mayPaste: boolean; taken: (keyof Shortcuts)[] }

export function homeCards(settings: Settings, { local, check, mayPaste, taken }: Found): HomeCard[] {
  const { card } = serverState(settings, local, check)
  const unfinished = !settings.onboarding.finished
  const cards: HomeCard[] = []
  if (unfinished) cards.push({ kind: 'setup' })
  // Setup asks for the server too, so an unfinished setup with no server is one thing to do, not two.
  if (card && !(unfinished && card.kind === 'noServer')) cards.push(card)
  if (!mayPaste && !unfinished) cards.push({ kind: 'paste' })
  if (taken.length > 0) cards.push({ kind: 'taken', fields: taken })
  return cards
}
