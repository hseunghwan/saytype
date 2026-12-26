import { createRoot } from 'react-dom/client'
import { Overlay } from './overlay/Overlay'
import './styles/tokens.css'
import './styles/overlay.css'

async function start() {
  if (import.meta.env.DEV && !('__TAURI_INTERNALS__' in window)) {
    const { installMock } = await import('./mock')
    installMock(location.search)
  }
  const root = document.getElementById('root')
  if (root) createRoot(root).render(<Overlay />)
}

void start()
