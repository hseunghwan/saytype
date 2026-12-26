import { createRoot } from 'react-dom/client'
import type { Page, SetupStep } from './api'
import { App } from './app/App'
import './styles/tokens.css'
import './styles/main.css'

const PAGES: readonly string[] = ['home', 'history', 'dictionary', 'server', 'settings', 'setup'] satisfies Page[]

/** The window opens as index.html?page=history when the overlay or the tray asks for a page. */
function askedPage(search: string): Page | undefined {
  const page = new URLSearchParams(search).get('page')
  return page && PAGES.includes(page) ? (page as Page) : undefined
}

async function start() {
  let step: SetupStep | undefined
  if (import.meta.env.DEV && !('__TAURI_INTERNALS__' in window)) {
    const { installMock, mockStep } = await import('./mock')
    step = mockStep(location.search)
    installMock(location.search)
  }
  const root = document.getElementById('root')
  if (root) createRoot(root).render(<App firstPage={askedPage(location.search)} firstStep={step} />)
}

void start()
