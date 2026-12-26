import type { Platform, Shortcuts } from '../api'

export const DEFAULT_SHORTCUTS: Shortcuts = { dictate: 'Ctrl+Alt+Space', edit: 'Ctrl+Alt+E', translate: 'Ctrl+Alt+Shift+Space' }

export type KeyPress = Pick<KeyboardEvent, 'code' | 'ctrlKey' | 'altKey' | 'shiftKey' | 'metaKey'>

const NAMED = new Set([
  'Space', 'Enter', 'Tab', 'Backspace', 'Delete', 'Insert', 'Home', 'End', 'PageUp', 'PageDown', 'Escape',
  'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight',
  'Minus', 'Equal', 'BracketLeft', 'BracketRight', 'Backslash', 'Semicolon', 'Quote', 'Backquote', 'Comma', 'Period', 'Slash',
])

const CAPS: Record<string, string> = {
  ArrowUp: '↑', ArrowDown: '↓', ArrowLeft: '←', ArrowRight: '→', PageUp: 'PgUp', PageDown: 'PgDn', Delete: 'Del', Insert: 'Ins', Escape: 'Esc',
  Minus: '-', Equal: '=', BracketLeft: '[', BracketRight: ']', Backslash: '\\', Semicolon: ';', Quote: "'", Backquote: '`', Comma: ',', Period: '.', Slash: '/',
}

export const heldModifiers = (e: KeyPress) =>
  [e.ctrlKey && 'Ctrl', e.altKey && 'Alt', e.shiftKey && 'Shift', e.metaKey && 'Super'].filter((name) => name !== false)

/** The main key. It reads `code`, because `key` is "Process" while a Korean input method is on. */
function mainKey(code: string): string | null {
  const plain = /^(?:Key([A-Z])|Digit(\d))$/.exec(code)
  if (plain) return plain[1] ?? plain[2] ?? null
  return NAMED.has(code) || /^(F([1-9]|1\d|2[0-4])|Numpad\d)$/.test(code) ? code : null
}

/** null while only modifiers, or a key that cannot be part of a shortcut, are down. */
export function accelerator(e: KeyPress): string | null {
  const key = mainKey(e.code)
  return key && [...heldModifiers(e), key].join('+')
}

export const keyCaps = (shortcut: string, os: Platform['os']) =>
  shortcut.split('+').map((key) => (key === 'Super' && os === 'windows' ? 'Win' : key.startsWith('Numpad') ? `Num ${key.slice(6)}` : (CAPS[key] ?? key)))
