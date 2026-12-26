import { Fragment, useId, useState, type ButtonHTMLAttributes, type ReactNode, type SelectHTMLAttributes } from 'react'
import { keyCaps } from '../lib/shortcut'
import { useApp } from '../app/store'
import { Icon, type IconName } from './icons'

type ButtonProps = ButtonHTMLAttributes<HTMLButtonElement> & { 'data-autofocus'?: boolean; look?: 'primary' | 'secondary' | 'plain' | 'danger'; icon?: IconName; large?: boolean }

export function Button({ look = 'secondary', icon, large, className = '', children, ...rest }: ButtonProps) {
  return (
    <button type="button" className={`button ${look} ${large ? 'large' : ''} ${className}`} {...rest}>
      {icon && <Icon name={icon} size={18} />}
      {children}
    </button>
  )
}

export function IconButton({ icon, label, className = '', ...rest }: ButtonHTMLAttributes<HTMLButtonElement> & { icon: IconName; label: string }) {
  return (
    <button type="button" className={`icon-button ${className}`} aria-label={label} title={label} {...rest}>
      <Icon name={icon} />
    </button>
  )
}

export const Spinner = () => <span className="spinner" aria-hidden="true" />

export function Tag({ icon, children }: { icon?: IconName; children: ReactNode }) {
  return (
    <span className="tag">
      {icon && <Icon name={icon} size={14} />}
      {children}
    </span>
  )
}

/** A settings row: icon, title and note on the left, the control on the right. */
export function Row({ icon, title, note, id, children }: { icon?: IconName; title: ReactNode; note?: ReactNode; id?: string; children?: ReactNode }) {
  return (
    <div className="row">
      {icon && <Icon name={icon} />}
      <div className="row-text">
        <span className="row-title" id={id}>{title}</span>
        {note && <span className="note">{note}</span>}
      </div>
      {children}
    </div>
  )
}

export function RowButton({ icon, title, note, value, onClick }: { icon?: IconName; title: string; note?: string; value?: string; onClick: () => void }) {
  return (
    <button type="button" className="row" onClick={onClick}>
      {icon && <Icon name={icon} />}
      <span className="row-text">
        <span className="row-title">{title}</span>
        {note && <span className="note">{note}</span>}
      </span>
      {value && <span className="row-value">{value}</span>}
      <Icon name="chevron" size={16} />
    </button>
  )
}

export function SwitchRow({ icon, title, note, checked, onChange }: { icon?: IconName; title: string; note?: string; checked: boolean; onChange: (on: boolean) => void }) {
  return (
    <label className="row switch-row">
      {icon && <Icon name={icon} />}
      <span className="row-text">
        <span className="row-title">{title}</span>
        {note && <span className="note">{note}</span>}
      </span>
      <input type="checkbox" role="switch" className="switch" checked={checked} onChange={(e) => onChange(e.target.checked)} />
    </label>
  )
}

export function Select({ children, ...rest }: SelectHTMLAttributes<HTMLSelectElement>) {
  return (
    <span className="select">
      <select {...rest}>{children}</select>
      <Icon name="chevron" size={14} />
    </span>
  )
}

export function Segmented<T extends string>({ label, value, options, onChange }: { label: string; value: T; options: { value: T; label: ReactNode }[]; onChange: (value: T) => void }) {
  const name = useId()
  return (
    <div className="segmented" role="radiogroup" aria-label={label}>
      {options.map((option) => (
        <label key={option.value}>
          <input type="radio" name={name} checked={option.value === value} onChange={() => onChange(option.value)} />
          <span>{option.label}</span>
        </label>
      ))}
    </div>
  )
}

export function Section({ title, action, children }: { title: string; action?: ReactNode; children: ReactNode }) {
  const id = useId()
  return (
    <section aria-labelledby={id}>
      <div className="section-head">
        <h2 id={id}>{title}</h2>
        {action}
      </div>
      {children}
    </section>
  )
}

export type Tone = 'neutral' | 'warning' | 'error'

export function NoticeCard({ tone = 'neutral', icon, title, body, children }: { tone?: Tone; icon: IconName; title: string; body?: ReactNode; children?: ReactNode }) {
  return (
    <div className={`notice ${tone}`}>
      <Icon name={icon} />
      <div>
        <strong>{title}</strong>
        {body && <p>{body}</p>}
        {children && <div className="actions">{children}</div>}
      </div>
    </div>
  )
}

export function EmptyState({ icon, title, body, children }: { icon: IconName; title: string; body: string; children?: ReactNode }) {
  return (
    <div className="empty">
      <span className="tile"><Icon name={icon} size={26} /></span>
      <h2>{title}</h2>
      <p>{body}</p>
      {children}
    </div>
  )
}

export function SearchField({ value, onChange, label, autoFocus }: { value: string; onChange: (value: string) => void; label: string; autoFocus?: boolean }) {
  const { t } = useApp()
  return (
    <div className="search">
      <Icon name="search" size={18} />
      <input type="text" role="searchbox" value={value} onChange={(e) => onChange(e.target.value)} placeholder={label} aria-label={label} data-autofocus={autoFocus || undefined} spellCheck={false} />
      {value && <IconButton icon="close" label={t.common.clearSearch} onClick={() => onChange('')} />}
    </div>
  )
}

interface FieldProps { label: string; value: string; onChange: (value: string) => void; help?: string; error?: string | null; placeholder?: string; hidden?: boolean; mono?: boolean; autoFocus?: boolean; trailing?: ReactNode }

export function TextField({ label, value, onChange, help, error, placeholder, hidden, mono, autoFocus, trailing }: FieldProps) {
  const id = useId()
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <div className={`input ${error ? 'bad' : ''}`}>
        <input
          id={id}
          type={hidden ? 'password' : 'text'}
          className={mono ? 'mono' : ''}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder={placeholder}
          data-autofocus={autoFocus || undefined}
          autoComplete="off"
          spellCheck={false}
          aria-invalid={!!error}
          aria-describedby={`${id}-note`}
        />
        {trailing}
      </div>
      <span id={`${id}-note`} className={error ? 'note bad' : 'note'} role={error ? 'alert' : undefined}>{error ?? help}</span>
    </div>
  )
}

export function Disclosure({ label, children }: { label: string; children: ReactNode }) {
  const [open, setOpen] = useState(false)
  const id = useId()
  return (
    <div className="disclosure">
      <button type="button" className="disclosure-head" aria-expanded={open} aria-controls={id} onClick={() => setOpen(!open)}>
        <Icon name="chevron" size={16} />
        {label}
      </button>
      <div id={id} hidden={!open} className="disclosure-body">{children}</div>
    </div>
  )
}

export function Keys({ shortcut }: { shortcut: string }) {
  const { platform } = useApp()
  return (
    <span className="keys">
      {keyCaps(shortcut, platform.os).map((cap) => <kbd key={cap}>{cap}</kbd>)}
    </span>
  )
}

/** Copy with {dictate}, {edit} and {translate} drawn as the user's own shortcuts. */
export function WithKeys({ text, keyFor }: { text: string; keyFor?: 'dictate' | 'edit' | 'translate' }) {
  const { shortcuts } = useApp().settings
  return text.split(/\{(\w+)\}/).map((part, index) => {
    if (index % 2 === 0) return <Fragment key={index}>{part}</Fragment>
    const name = part === 'key' ? keyFor : part
    return name === 'dictate' || name === 'edit' || name === 'translate' ? <Keys key={index} shortcut={shortcuts[name]} /> : null
  })
}

export function Steps({ items }: { items: string[] }) {
  return (
    <ol className="steps">
      {items.map((item) => <li key={item}><span><WithKeys text={item} /></span></li>)}
    </ol>
  )
}

export function Levels({ levels, live = true }: { levels: number[]; live?: boolean }) {
  return (
    <span className={live ? 'levels' : 'levels still'} aria-hidden="true">
      {[0, 1, 2, 3, 4].map((i) => <i key={i} style={{ transform: `scaleY(${Math.max(0.14, Math.min(1, levels[i] ?? 0))})` }} />)}
    </span>
  )
}
