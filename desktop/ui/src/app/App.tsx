import { useCallback, useEffect, useState } from 'react'
import { api, on, type Page, type SetupStep } from '../api'
import { strings } from '../strings'
import { Dictionary } from '../pages/Dictionary'
import { History } from '../pages/History'
import { Home } from '../pages/Home'
import { Server } from '../pages/Server'
import { Settings } from '../pages/Settings'
import { Setup } from '../setup/Setup'
import { Icon, VoiceMark, type IconName } from '../ui/icons'
import { useEvent, useLoaded } from './hooks'
import { AppProvider, useApp } from './store'

const load = async () => ({ settings: await api.settings(), platform: await api.platform() })

export function App({ firstPage, firstStep }: { firstPage?: Page; firstStep?: SetupStep }) {
  const { data, error, reload } = useLoaded(load)
  const [chosen, setChosen] = useState<Page | null>(firstPage ?? null)
  const go = useCallback((page: Page) => setChosen(page), [])
  if (!data) return error === undefined ? null : <StartFailed error={error} onRetry={reload} />
  const page = chosen ?? (data.settings.onboarding.finished ? 'home' : 'setup')
  return (
    <AppProvider initial={data.settings} platform={data.platform} go={go}>
      <Shell page={page} go={go} firstStep={firstStep} />
    </AppProvider>
  )
}

/** Without settings there is no chosen language or theme, so this follows the system. */
function StartFailed({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  const t = strings(navigator.language.toLowerCase().startsWith('ko') ? 'ko' : 'en')
  return (
    <main className="start-failed" role="alert">
      <h1>{t.common.loadFailed}</h1>
      <p>{String(error)}</p>
      <button type="button" className="button secondary" onClick={onRetry}>{t.common.tryAgain}</button>
    </main>
  )
}

const NAV: { page: Exclude<Page, 'setup'>; icon: IconName }[] = [
  { page: 'home', icon: 'home' },
  { page: 'history', icon: 'history' },
  { page: 'dictionary', icon: 'dictionary' },
  { page: 'server', icon: 'server' },
  { page: 'settings', icon: 'settings' },
]
const PAGES = { home: Home, history: History, dictionary: Dictionary, server: Server, settings: Settings }

function Shell({ page, go, firstStep }: { page: Page; go: (page: Page) => void; firstStep?: SetupStep }) {
  const { t, settings } = useApp()
  const { privacyAccepted } = settings.onboarding
  useEvent(on.navigate, go)
  useEffect(() => {
    document.documentElement.dataset.theme = settings.appearance
  }, [settings.appearance])

  // Nothing works before the user has agreed to where the voice goes.
  if (page === 'setup' || !privacyAccepted) return <Setup startAt={firstStep} />
  const View = PAGES[page]
  return (
    <div className="shell">
      <nav aria-label={t.nav.label}>
        <span className="brand"><span className="brand-mark"><VoiceMark size={18} /></span>SayType</span>
        {NAV.map(({ page: name, icon }) => (
          <button key={name} type="button" aria-current={name === page ? 'page' : undefined} onClick={() => go(name)}>
            <Icon name={icon} />
            {t.nav[name]}
          </button>
        ))}
      </nav>
      <main key={page}><View /></main>
    </div>
  )
}
