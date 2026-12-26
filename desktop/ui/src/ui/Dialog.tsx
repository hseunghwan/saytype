import { useEffect, useId, useRef, type ReactNode } from 'react'
import { useApp } from '../app/store'
import { Button, IconButton } from './controls'

/** The native dialog keeps the focus inside, closes with Esc and gives the focus back. */
function Modal({ className, labelledBy, onClose, children }: { className: string; labelledBy: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialog = ref.current
    const opener = document.activeElement
    dialog?.showModal()
    // React's autoFocus runs while the dialog is still closed, when nothing in it can take the focus.
    dialog?.querySelector<HTMLElement>('[data-autofocus]')?.focus()
    return () => {
      dialog?.close()
      if (opener instanceof HTMLElement) opener.focus()
    }
  }, [])
  return (
    <dialog
      ref={ref}
      className={className}
      aria-labelledby={labelledBy}
      onCancel={(e) => {
        e.preventDefault()
        onClose()
      }}
      onMouseDown={(e) => {
        if (e.target === ref.current) onClose()
      }}
    >
      <div className="dialog-body">{children}</div>
    </dialog>
  )
}

export function Dialog({ title, onClose, children, footer }: { title: string; onClose: () => void; children: ReactNode; footer?: ReactNode }) {
  const { t } = useApp()
  const id = useId()
  return (
    <Modal className="dialog" labelledBy={id} onClose={onClose}>
      <header>
        <h2 id={id}>{title}</h2>
        <IconButton icon="close" label={t.common.close} onClick={onClose} />
      </header>
      <div className="dialog-scroll">{children}</div>
      {footer && <footer>{footer}</footer>}
    </Modal>
  )
}

export function ConfirmDelete({ title, body, onConfirm, onClose }: { title: string; body: string; onConfirm: () => void; onClose: () => void }) {
  const { t } = useApp()
  const id = useId()
  return (
    <Modal className="dialog confirm" labelledBy={id} onClose={onClose}>
      <h2 id={id}>{title}</h2>
      <p>{body}</p>
      <footer>
        <Button look="plain" data-autofocus onClick={onClose}>{t.common.cancel}</Button>
        <Button look="danger" onClick={() => { onClose(); onConfirm() }}>{t.common.delete}</Button>
      </footer>
    </Modal>
  )
}
