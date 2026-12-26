import type { ReactNode } from 'react'
import { WithKeys } from '../ui/controls'

export function StepLayout({ title, body, footer, children }: { title: string; body?: string; footer: ReactNode; children: ReactNode }) {
  return (
    <>
      <div className="step-scroll">
        <div className="step">
          <h1>{title}</h1>
          {body && <p className="lead"><WithKeys text={body} /></p>}
          {children}
        </div>
      </div>
      <footer>
        <div className="step-actions">{footer}</div>
      </footer>
    </>
  )
}
