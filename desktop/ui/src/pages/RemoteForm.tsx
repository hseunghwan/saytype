import { useRef, useState } from 'react'
import { api, type ServerSettings } from '../api'
import { useApp } from '../app/store'
import type { Strings } from '../strings'
import { Button, Disclosure, IconButton, TextField } from '../ui/controls'
import { ServerCheckCard } from './ServerCheckCard'

const DEFAULTS = { sttModel: 'whisper-1', llmModel: 'default' }
type AddressProblem = keyof Strings['server']['addressProblems']
type RemoteFormState = ReturnType<typeof useRemoteForm>

/** The address, token and models of a gateway on another PC, until they are saved. */
export function useRemoteForm() {
  const { settings, update, check, checking, testServer, fail } = useApp()
  const saved = settings.server
  const here = saved.localFolder !== null
  // The gateway on this PC has its own address and token. They are no use for reaching another PC.
  const [draft, setDraft] = useState<ServerSettings>(() => ({ ...saved, localFolder: null, ...(here && { baseUrl: '', token: '' }) }))
  const [problem, setProblem] = useState<AddressProblem | null>(null)
  const [saving, setSaving] = useState(false)
  const changed = here || (['baseUrl', 'token', 'sttModel', 'llmModel'] as const).some((key) => draft[key] !== saved[key])

  function edit(change: Partial<ServerSettings>) {
    setDraft((old) => ({ ...old, ...change }))
    if (change.baseUrl !== undefined) setProblem(null)
  }

  async function save() {
    const found = await api.addressProblem(draft.baseUrl)
    setProblem(found)
    if (found) return
    const server: ServerSettings = {
      baseUrl: draft.baseUrl.trim(),
      token: draft.token.trim(),
      sttModel: draft.sttModel.trim() || DEFAULTS.sttModel,
      llmModel: draft.llmModel.trim() || DEFAULTS.llmModel,
      localFolder: null,
    }
    // The Rust side may complete the address, and the form should show what was stored.
    if (await update((s) => ({ ...s, server }))) setDraft((await api.settings()).server)
  }

  /** Saving also tests, because the server is checked whenever its settings change. */
  async function submit() {
    if (!changed && draft.baseUrl) return testServer()
    setSaving(true)
    await save().catch(fail)
    setSaving(false)
  }

  return { draft, edit, problem, changed, submit, busy: saving || (checking && !check), ready: !changed && check?.kind === 'ready' }
}

export function RemoteFields({ form }: { form: RemoteFormState }) {
  const { t, toast } = useApp()
  const { draft, edit, problem } = form
  const [revealed, setRevealed] = useState(false)
  const box = useRef<HTMLFormElement>(null)

  async function paste() {
    try {
      edit({ token: (await navigator.clipboard.readText()).trim() })
    } catch {
      box.current?.querySelector<HTMLInputElement>('input[type=password]')?.focus()
      toast(t.server.tokenPasteBlocked)
    }
  }

  return (
    <form
      className="stack"
      ref={box}
      onSubmit={(e) => {
        e.preventDefault()
        void form.submit()
      }}
    >
      {!form.changed && <ServerCheckCard />}
      <TextField
        label={t.server.address}
        value={draft.baseUrl}
        onChange={(baseUrl) => edit({ baseUrl })}
        placeholder="http://100.64.0.1:8787/v1"
        help={t.server.addressHelp}
        error={problem && t.server.addressProblems[problem]}
      />
      <TextField
        label={t.server.token}
        value={draft.token}
        onChange={(token) => edit({ token })}
        placeholder={t.server.tokenHint}
        help={t.server.tokenHelp}
        hidden={!revealed}
        mono={draft.token !== ''}
        trailing={
          draft.token === '' ? (
            <IconButton icon="paste" label={t.server.tokenPaste} onClick={() => void paste()} />
          ) : (
            <IconButton icon={revealed ? 'eyeOff' : 'eye'} label={revealed ? t.server.tokenHide : t.server.tokenShow} onClick={() => setRevealed(!revealed)} />
          )
        }
      />
      <Disclosure label={t.server.advanced}>
        <TextField label={t.server.sttModel} value={draft.sttModel} onChange={(sttModel) => edit({ sttModel })} />
        <TextField label={t.server.llmModel} value={draft.llmModel} onChange={(llmModel) => edit({ llmModel })} help={t.server.modelHelp} />
      </Disclosure>
      {/* Enter submits a form of several fields only when it has a submit button, and the visible one can be outside. */}
      <button type="submit" hidden />
    </form>
  )
}

export function RemoteForm() {
  const { t } = useApp()
  const form = useRemoteForm()
  const unsaved = form.changed && (form.draft.baseUrl !== '' || form.draft.token !== '')
  return (
    <div className="stack">
      <RemoteFields form={form} />
      <div className="actions">
        <Button look={form.changed ? 'primary' : 'secondary'} disabled={form.busy} onClick={() => void form.submit()}>
          {form.changed ? t.server.saveTest : t.server.test}
        </Button>
        {unsaved && <span className="note">{t.server.unsaved}</span>}
      </div>
    </div>
  )
}
