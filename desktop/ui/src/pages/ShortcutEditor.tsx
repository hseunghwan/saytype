import { useEffect, useRef, useState, type KeyboardEvent } from 'react'
import { api, type ShortcutProblem, type Shortcuts } from '../api'
import { useApp } from '../app/store'
import { accelerator, DEFAULT_SHORTCUTS, heldModifiers } from '../lib/shortcut'
import { Button, Keys } from '../ui/controls'
import { Icon, type IconName } from '../ui/icons'

const FIELDS: { field: keyof Shortcuts; icon: IconName }[] = [
  { field: 'dictate', icon: 'mic' },
  { field: 'edit', icon: 'edit' },
  { field: 'translate', icon: 'translate' },
]

export function ShortcutEditor() {
  const { t, settings, update, fail } = useApp()
  const [recording, setRecording] = useState<keyof Shortcuts | null>(null)
  const [problem, setProblem] = useState<{ field: keyof Shortcuts; kind: ShortcutProblem } | null>(null)
  const current = settings.shortcuts
  const isDefault = FIELDS.every(({ field }) => current[field] === DEFAULT_SHORTCUTS[field])

  async function record(field: keyof Shortcuts, shortcut: string) {
    setRecording(null)
    if (shortcut === current[field]) return
    const shortcuts = { ...current, [field]: shortcut }
    try {
      const kind = await api.shortcutProblem(shortcuts, field)
      if (kind) setProblem({ field, kind })
      else await update((s) => ({ ...s, shortcuts }))
    } catch (e) {
      fail(e)
    }
  }

  return (
    <div>
      <div className="rows">
        {FIELDS.map(({ field, icon }) => (
          <div className="row shortcut-row" key={field}>
            <Icon name={icon} />
            <div className="row-text">
              <span className="row-title">{t.use[field]}</span>
              {recording === field && <span className="note">{t.shortcuts.pressHint}</span>}
              {problem?.field === field && <span className="note bad" role="alert">{t.shortcuts.problems[problem.kind]}</span>}
            </div>
            {recording === field ? (
              <Recorder onRecord={(shortcut) => void record(field, shortcut)} onCancel={() => setRecording(null)} />
            ) : (
              <>
                <Keys shortcut={current[field]} />
                <Button
                  aria-label={t.shortcuts.changeLabel(t.use[field])}
                  onClick={() => {
                    setProblem(null)
                    setRecording(field)
                  }}
                >
                  {t.shortcuts.change}
                </Button>
              </>
            )}
          </div>
        ))}
      </div>
      {!isDefault && (
        <Button
          look="plain"
          className="reset"
          onClick={() => {
            setProblem(null)
            void update((s) => ({ ...s, shortcuts: DEFAULT_SHORTCUTS }))
          }}
        >
          {t.shortcuts.reset}
        </Button>
      )}
    </div>
  )
}

function Recorder({ onRecord, onCancel }: { onRecord: (shortcut: string) => void; onCancel: () => void }) {
  const { t, fail } = useApp()
  const [held, setHeld] = useState('')
  const pressed = useRef<string | null>(null)
  const box = useRef<HTMLButtonElement>(null)

  // Shortcuts stay off only while this is on screen, whichever way it goes away.
  useEffect(() => {
    api.pauseShortcuts(true).catch(fail)
    box.current?.focus()
    return () => void api.pauseShortcuts(false).catch(fail)
  }, [fail])

  function onKeyDown(e: KeyboardEvent) {
    const press = e.nativeEvent
    const modifiers = heldModifiers(press)
    if (press.code === 'Tab' && !press.ctrlKey && !press.altKey && !press.metaKey) return
    e.preventDefault()
    e.stopPropagation()
    if (press.code === 'Escape' && modifiers.length === 0) return onCancel()
    pressed.current = accelerator(press) ?? pressed.current
    setHeld(pressed.current ?? modifiers.join('+'))
  }

  // Taken on release: a new shortcut that is still held down when it starts to work would start a recording.
  function onKeyUp(e: KeyboardEvent) {
    if (pressed.current) onRecord(pressed.current)
    else setHeld(heldModifiers(e.nativeEvent).join('+'))
  }

  return (
    <button type="button" ref={box} className="recorder" onKeyDown={onKeyDown} onKeyUp={onKeyUp} onBlur={onCancel}>
      {held ? <Keys shortcut={held} /> : t.shortcuts.press}
    </button>
  )
}
