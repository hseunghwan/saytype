import type { Term } from '../api'

export type TermFilter = 'all' | Term['source']
export type TermProblem = 'empty' | 'tooLong' | 'duplicate'

export const MAX_TERM_LENGTH = 120

export function filterTerms(terms: Term[], filter: TermFilter, query: string): Term[] {
  const needle = query.trim().toLowerCase()
  return terms.filter((t) => (filter === 'all' || t.source === filter) && t.term.toLowerCase().includes(needle))
}

export function termProblem(raw: string, editing: Term | null, terms: Term[]): TermProblem | null {
  const term = raw.trim()
  if (!term) return 'empty'
  if (term.length > MAX_TERM_LENGTH) return 'tooLong'
  return terms.some((t) => t.term === term && t.id !== editing?.id) ? 'duplicate' : null
}
