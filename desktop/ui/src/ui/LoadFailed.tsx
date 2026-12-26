import { useApp } from '../app/store'
import { errorText } from '../lib/format'
import { Button, NoticeCard } from './controls'

export function LoadFailed({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  const { t } = useApp()
  const { title, detail } = errorText(error, t)
  return (
    <NoticeCard tone="error" icon="warning" title={t.common.loadFailed} body={detail ?? title}>
      <Button onClick={onRetry}>{t.common.tryAgain}</Button>
    </NoticeCard>
  )
}
