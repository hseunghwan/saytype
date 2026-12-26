import { useState } from 'react'
import { api, type LocalServer } from '../api'
import { useLoaded } from '../app/hooks'
import { useApp } from '../app/store'
import type { Strings } from '../strings'
import { Button, Disclosure, IconButton, NoticeCard, RowButton, Spinner } from '../ui/controls'
import { ServerCheckCard } from './ServerCheckCard'

export function LocalGateway() {
  const { settings, local } = useApp()
  const folder = settings.server.localFolder
  // A gateway can still be running here after the user connected to another PC.
  if (folder === null && local.state === 'off') return <FolderChoice />
  return <Running folder={folder} />
}

function describe(local: LocalServer, t: Strings): { title: string; body: string } {
  const words = t.server.local
  switch (local.state) {
    case 'off':
      return { title: words.off, body: words.offBody }
    case 'installing':
      return { title: words.installing, body: words.installingBody }
    case 'starting':
      return { title: words.starting, body: words.startingBody }
    case 'running':
      return { title: words.running, body: local.adopted ? words.adoptedBody : words.runningBody }
    case 'failed':
      return words.failed[local.reason]
  }
}

function Running({ folder }: { folder: string | null }) {
  const { t, local, check, settings, toast, fail } = useApp()
  const [revealed, setRevealed] = useState(false)
  const { token } = settings.server
  const copy = (text: string) => api.copy(text).then(() => toast(t.common.copied), fail)
  const words = t.server.local
  const { title, body } = describe(local, t)
  const busy = local.state === 'installing' || local.state === 'starting'
  const failed = local.state === 'failed'
  const ready = local.state === 'running' && folder !== null && check?.kind === 'ready' ? check : null
  const phoneUrl = local.state === 'running' ? local.phoneUrl : null
  const canStop = busy || (local.state === 'running' && !local.adopted)
  return (
    <div className="stack">
      <div className={failed ? 'gateway error' : 'gateway'} role="status">
        <div className="gateway-state">
          {busy ? <Spinner /> : <span className={`dot ${local.state}`} />}
          <div>
            <strong>{title}</strong>
            <p>{body}</p>
            {ready && <p className="note">{t.server.readyBody(ready.sttModel ?? '?', ready.llmModel ?? '?')}</p>}
          </div>
        </div>
        {failed && local.detail && <pre>{local.detail}</pre>}
        <div className="actions">
          {(local.state === 'off' || (failed && local.reason !== 'noFolder')) && (
            <Button look="primary" onClick={() => api.startLocalServer().catch(fail)}>{words.start}</Button>
          )}
          {canStop && <Button onClick={() => api.stopLocalServer().catch(fail)}>{words.stop}</Button>}
          <Button look="plain" onClick={() => api.openServerLog().catch(fail)}>{words.openLog}</Button>
        </div>
      </div>
      {local.state === 'running' && folder !== null && !ready && <ServerCheckCard />}
      {local.state === 'running' && (
        <div className="field">
          <span className="field-label">{words.phone}</span>
          {phoneUrl ? (
            <>
              <div className="input">
                <code>{phoneUrl}</code>
                <IconButton icon="copy" label={words.phoneCopy} onClick={() => copy(phoneUrl)} />
              </div>
              {folder !== null && <div className="input">
                <code>{revealed ? token : '•'.repeat(24)}</code>
                <IconButton icon={revealed ? 'eyeOff' : 'eye'} label={revealed ? t.server.tokenHide : t.server.tokenShow} onClick={() => setRevealed(!revealed)} />
                <IconButton icon="copy" label={words.tokenCopy} onClick={() => copy(token)} />
              </div>}
              <span className="note">{words.phoneBody}</span>
            </>
          ) : (
            <span className="note">{words.phoneNone}</span>
          )}
        </div>
      )}
      {folder !== null && (
        <p className="note folder">{words.folder} <code>{folder}</code></p>
      )}
      {failed && local.reason === 'noFolder' ? <FolderChoice /> : <Disclosure label={words.change}><FolderChoice /></Disclosure>}
    </div>
  )
}

/** Found folders, a new gateway, or a folder the user points at. */
function FolderChoice() {
  const { t, settings, adopt, fail } = useApp()
  const { data: found, error, reload } = useLoaded(api.foundServerFolders)
  const [busy, setBusy] = useState(false)
  const words = t.server.local

  async function choose(pick: () => Promise<string | null | undefined>) {
    setBusy(true)
    try {
      const folder = await pick()
      if (folder !== undefined) adopt(await api.useLocalServer(folder))
    } catch (e) {
      fail(e)
    }
    setBusy(false)
  }

  const others = found?.filter((folder) => folder !== settings.server.localFolder) ?? []
  return (
    <div className="stack">
      {settings.server.localFolder === null && (
        <div>
          <h2>{words.choose}</h2>
          <p className="lead">{words.chooseBody}</p>
        </div>
      )}
      <fieldset className="rows choices" disabled={busy}>
        {others.map((folder) => (
          <RowButton key={folder} icon="check" title={words.found} note={folder} onClick={() => void choose(() => Promise.resolve(folder))} />
        ))}
        <RowButton icon="add" title={words.fresh} note={words.freshBody} onClick={() => void choose(() => Promise.resolve(null))} />
        <RowButton icon="folder" title={words.pick} note={words.pickBody} onClick={() => void choose(async () => (await api.pickServerFolder()) ?? undefined)} />
      </fieldset>
      {error !== undefined && <NoticeCard tone="warning" icon="warning" title={t.common.loadFailed}><Button onClick={reload}>{t.common.tryAgain}</Button></NoticeCard>}
      <p className="note">{words.needs}</p>
    </div>
  )
}
