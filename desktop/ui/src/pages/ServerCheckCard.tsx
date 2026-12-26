import { useLasting } from '../app/hooks'
import { useApp } from '../app/store'
import { NoticeCard, Spinner } from '../ui/controls'

/** The result of the last check of the saved server. */
export function ServerCheckCard() {
  const { t, settings, check, checking } = useApp()
  const slow = useLasting(checking && !check)
  const here = settings.server.localFolder !== null
  return (
    <div role="status" className="check-result">
      {slow && <p className="busy"><Spinner />{t.server.checking}</p>}
      {check?.kind === 'ready' && (
        <NoticeCard icon="check" title={t.server.ready} body={t.server.readyBody(check.sttModel ?? '?', check.llmModel ?? '?')} />
      )}
      {check && check.kind !== 'ready' && (
        <NoticeCard tone="error" icon="server" {...(here && check.kind === 'unreachable' ? t.server.unreachableLocal : t.server.problems[check.kind])} />
      )}
    </div>
  )
}
