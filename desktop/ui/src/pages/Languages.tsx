import { useMemo, useState } from 'react'
import { useApp } from '../app/store'
import { languageName, matchesLanguage, spokenLanguages, translationLanguages, VARIANTS, variantName, type LanguageOption } from '../lib/languages'
import { Button, EmptyState, IconButton, Row, SearchField, Select } from '../ui/controls'
import { Dialog } from '../ui/Dialog'
import { Icon } from '../ui/icons'

const MAX_TARGETS = 3

function LanguageList({ options, chosen, onPick }: { options: LanguageOption[]; chosen?: string; onPick: (code: string) => void }) {
  return options.map((option) => (
    <button key={option.code} type="button" className="row choice" aria-pressed={option.code === chosen} onClick={() => onPick(option.code)}>
      <span className="row-text">
        <span className="row-title">{option.name}</span>
        {option.nativeName !== option.name && <span className="note" lang={option.code}>{option.nativeName}</span>}
      </span>
      {option.code === chosen && <Icon name="check" size={18} />}
    </button>
  ))
}

function NoLanguage({ query }: { query: string }) {
  const { t } = useApp()
  return <EmptyState icon="search" title={t.dictionary.noMatch(query.trim())} body={t.settings.languageNoneBody} />
}

export function RecognitionDialog({ onClose }: { onClose: () => void }) {
  const { t, lang, settings, update } = useApp()
  const [query, setQuery] = useState('')
  const options = useMemo(() => spokenLanguages(lang), [lang])
  const shown = options.filter((option) => matchesLanguage(option, query))

  function pick(recognitionLanguage: string | null) {
    void update((s) => ({ ...s, recognitionLanguage }))
    onClose()
  }

  return (
    <Dialog title={t.settings.recognition} onClose={onClose}>
      <p className="lead">{t.settings.recognitionBody}</p>
      <SearchField value={query} onChange={setQuery} label={t.settings.languageSearch} autoFocus />
      <div className="rows language-list">
        {!query.trim() && (
          <button type="button" className="row choice" aria-pressed={settings.recognitionLanguage === null} onClick={() => pick(null)}>
            <span className="row-text">
              <span className="row-title">{t.settings.recognitionAuto}</span>
              <span className="note">{t.settings.recognitionAutoBody}</span>
            </span>
            {settings.recognitionLanguage === null && <Icon name="check" size={18} />}
          </button>
        )}
        <LanguageList options={shown} chosen={settings.recognitionLanguage ?? undefined} onPick={pick} />
        {shown.length === 0 && <NoLanguage query={query} />}
      </div>
    </Dialog>
  )
}

export function TargetsEditor() {
  const { t, lang, settings, update } = useApp()
  const [adding, setAdding] = useState(false)
  const targets = settings.translationTargets
  const save = (translationTargets: string[]) => void update((s) => ({ ...s, translationTargets }))
  return (
    <div>
      <ol className="rows targets">
        {targets.map((code, index) => {
          const name = languageName(code, lang)
          return (
            <li key={code}>
              <Row title={name}>
                {index > 0 && (
                  <IconButton icon="up" label={t.settings.targetsUp(name)} onClick={() => save(targets.toSpliced(index, 1).toSpliced(index - 1, 0, code))} />
                )}
                <IconButton icon="close" label={t.settings.targetsRemove(name)} onClick={() => save(targets.filter((other) => other !== code))} />
              </Row>
            </li>
          )
        })}
      </ol>
      {targets.length < MAX_TARGETS ? (
        <Button className="add-target" icon="add" onClick={() => setAdding(true)}>{t.settings.targetsAdd}</Button>
      ) : (
        <p className="note add-target">{t.settings.targetsFull}</p>
      )}
      {adding && (
        <TargetDialog
          chosen={targets}
          onClose={() => setAdding(false)}
          onPick={(code) => {
            setAdding(false)
            save([...targets, code])
          }}
        />
      )}
    </div>
  )
}

function TargetDialog({ chosen, onPick, onClose }: { chosen: string[]; onPick: (code: string) => void; onClose: () => void }) {
  const { t, lang } = useApp()
  const [query, setQuery] = useState('')
  const options = useMemo(() => translationLanguages(lang), [lang])
  const shown = options.filter((option) => !chosen.includes(option.code) && matchesLanguage(option, query))
  return (
    <Dialog title={t.settings.targetsAdd} onClose={onClose}>
      <SearchField value={query} onChange={setQuery} label={t.settings.languageSearch} autoFocus />
      <div className="rows language-list">
        <LanguageList options={shown} onPick={onPick} />
        {shown.length === 0 && <NoLanguage query={query} />}
      </div>
    </Dialog>
  )
}

export function VariantsDialog({ onClose }: { onClose: () => void }) {
  const { t, lang, settings, update } = useApp()
  return (
    <Dialog title={t.settings.variants} onClose={onClose}>
      <p className="lead">{t.settings.variantsBody}</p>
      <div className="rows">
        {Object.entries(VARIANTS).map(([base, variants]) => (
          <Row key={base} id={`variant-${base}`} title={languageName(base, lang)}>
            <Select
              aria-labelledby={`variant-${base}`}
              value={variants.find((variant) => settings.languageVariants.includes(variant)) ?? ''}
              onChange={(e) => {
                const choice = e.target.value
                void update((s) => {
                  const rest = s.languageVariants.filter((variant) => !variants.includes(variant))
                  return { ...s, languageVariants: choice ? [...rest, choice] : rest }
                })
              }}
            >
              <option value="">{t.settings.variantsNone}</option>
              {variants.map((variant) => <option key={variant} value={variant}>{variantName(variant, lang)}</option>)}
            </Select>
          </Row>
        ))}
      </div>
      <p className="note">{t.settings.variantsOthers}</p>
    </Dialog>
  )
}
