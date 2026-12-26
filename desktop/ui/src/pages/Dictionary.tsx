import { useState } from 'react'
import { api, on, type Term } from '../api'
import { useEvent, useLoaded } from '../app/hooks'
import { useApp } from '../app/store'
import { filterTerms, MAX_TERM_LENGTH, termProblem, type TermFilter } from '../lib/dictionary'
import { Button, EmptyState, SearchField, Segmented, Tag, TextField } from '../ui/controls'
import { ConfirmDelete, Dialog } from '../ui/Dialog'
import { Icon } from '../ui/icons'
import { LoadFailed } from '../ui/LoadFailed'

export function Dictionary() {
  const { t, fail } = useApp()
  const { data: terms, error, reload } = useLoaded(api.terms)
  useEvent<void>(on.records, reload)
  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState<TermFilter>('all')
  const [editing, setEditing] = useState<Term | 'new' | null>(null)
  const [selected, setSelected] = useState<ReadonlySet<number> | null>(null)
  const [deleting, setDeleting] = useState(false)

  const all = terms ?? []
  const shown = filterTerms(all, filter, query)
  const chosen = all.filter((term) => selected?.has(term.id))
  const allChosen = shown.length > 0 && shown.every((term) => selected?.has(term.id))

  function toggle(ids: number[], on: boolean) {
    setSelected((old) => {
      const next = new Set(old)
      for (const id of ids) if (on) next.add(id); else next.delete(id)
      return next
    })
  }

  const [only] = chosen
  return (
    <div className="page">
      <header className="page-head">
        <h1>{t.nav.dictionary}</h1>
        <div className="actions">
          {all.length > 0 && !selected && <Button look="plain" icon="select" onClick={() => setSelected(new Set())}>{t.dictionary.select}</Button>}
          {all.length > 0 && <Button look="primary" icon="add" onClick={() => setEditing('new')}>{t.dictionary.add}</Button>}
        </div>
      </header>
      {error !== undefined && <LoadFailed error={error} onRetry={reload} />}
      {all.length > 0 && (
        <div className="toolbar">
          <SearchField value={query} onChange={setQuery} label={t.dictionary.search} />
          <Segmented
            label={t.dictionary.filter}
            value={filter}
            onChange={setFilter}
            options={(['all', 'auto', 'manual'] as const).map((value) => ({
              value,
              label: <>{t.dictionary[value]} <small>{filterTerms(all, value, '').length}</small></>,
            }))}
          />
        </div>
      )}
      {selected && (
        <div className="select-bar">
          <label className="check">
            <input type="checkbox" checked={allChosen} onChange={(e) => toggle(shown.map((term) => term.id), e.target.checked)} />
            {t.dictionary.selectAll}
          </label>
          <span className="note" aria-live="polite">{t.dictionary.selected(chosen.length)}</span>
          <Button look="danger" disabled={chosen.length === 0} onClick={() => setDeleting(true)}>{t.common.delete}</Button>
          <Button look="plain" onClick={() => setSelected(null)}>{t.common.done}</Button>
        </div>
      )}
      {terms && shown.length === 0 && <NoTerms query={query} filter={all.length === 0 ? 'all' : filter} onAdd={() => setEditing('new')} />}
      {shown.length > 0 && (
        <ul className="rows">
          {shown.map((term) => (
            <li key={term.id}>
              {selected ? (
                <label className="row check">
                  <input type="checkbox" checked={selected.has(term.id)} onChange={(e) => toggle([term.id], e.target.checked)} />
                  <TermText term={term} />
                </label>
              ) : (
                <button type="button" className="row term" onClick={() => setEditing(term)} title={t.dictionary.edit}>
                  <TermText term={term} />
                  <Icon name="edit" size={16} />
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
      {editing && (
        <TermDialog
          term={editing === 'new' ? null : editing}
          terms={all}
          onSaved={reload}
          onClose={() => setEditing(null)}
          onDelete={(term) => {
            setEditing(null)
            setSelected(new Set([term.id]))
            setDeleting(true)
          }}
        />
      )}
      {deleting && only && (
        <ConfirmDelete
          title={chosen.length === 1 ? t.dictionary.deleteOne(only.term) : t.dictionary.deleteMany(chosen.length)}
          body={t.dictionary.deleteBody}
          onConfirm={() => void api.deleteTerms(chosen.map((term) => term.id)).then(reload, fail)}
          onClose={() => {
            setDeleting(false)
            setSelected(null)
          }}
        />
      )}
    </div>
  )
}

function TermText({ term }: { term: Term }) {
  const { t } = useApp()
  return (
    <>
      <span className="row-text term-text">{term.term}</span>
      {term.source === 'auto' && <Tag icon="polish">{t.dictionary.learned}</Tag>}
    </>
  )
}

function NoTerms({ query, filter, onAdd }: { query: string; filter: TermFilter; onAdd: () => void }) {
  const { t } = useApp()
  if (query.trim()) return <EmptyState icon="search" title={t.dictionary.noMatch(query.trim())} body={t.dictionary.noMatchBody} />
  if (filter === 'auto') return <EmptyState icon="polish" title={t.dictionary.autoEmpty} body={t.dictionary.autoEmptyBody} />
  if (filter === 'manual') return <EmptyState icon="dictionary" title={t.dictionary.manualEmpty} body={t.dictionary.manualEmptyBody} />
  return (
    <EmptyState icon="dictionary" title={t.dictionary.empty} body={t.dictionary.emptyBody}>
      <Button look="primary" icon="add" onClick={onAdd}>{t.dictionary.add}</Button>
    </EmptyState>
  )
}

function TermDialog({ term, terms, onSaved, onClose, onDelete }: { term: Term | null; terms: Term[]; onSaved: () => void; onClose: () => void; onDelete: (term: Term) => void }) {
  const { t, toast, fail } = useApp()
  const [text, setText] = useState(term?.term ?? '')
  const [refused, setRefused] = useState(false)
  const problem = refused ? 'duplicate' : termProblem(text, term, terms)
  const error = problem === 'tooLong' ? t.dictionary.tooLong(MAX_TERM_LENGTH) : problem === 'duplicate' ? t.dictionary.duplicate : null

  async function save() {
    if (problem) return
    const word = text.trim()
    try {
      const saved = term ? word === term.term || (await api.renameTerm(term.id, word)) : await api.addTerm(word)
      if (!saved) return setRefused(true)
      toast(t.dictionary.saved(word))
      onSaved()
    } catch (e) {
      fail(e)
    }
    onClose()
  }

  return (
    <Dialog title={term ? t.dictionary.edit : t.dictionary.add} onClose={onClose}>
      <form
        className="stack"
        onSubmit={(e) => {
          e.preventDefault()
          void save()
        }}
      >
        <TextField
          label={t.dictionary.word}
          value={text}
          onChange={(value) => {
            setText(value)
            setRefused(false)
          }}
          help={t.dictionary.wordHelp}
          error={error}
          autoFocus
        />
        <div className="actions end">
          {term && <Button look="plain" className="danger-text start" onClick={() => onDelete(term)}>{t.common.delete}</Button>}
          <Button look="plain" onClick={onClose}>{t.common.cancel}</Button>
          <Button look="primary" type="submit" disabled={problem !== null}>{t.common.save}</Button>
        </div>
      </form>
    </Dialog>
  )
}
