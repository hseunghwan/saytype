import { describe, expect, test } from 'vitest'
import { accelerator, DEFAULT_SHORTCUTS, heldModifiers, keyCaps, type KeyPress } from '../src/lib/shortcut'

const press = (code: string, held = ''): KeyPress => ({ code, ctrlKey: held.includes('c'), altKey: held.includes('a'), shiftKey: held.includes('s'), metaKey: held.includes('m') })

describe('recording a shortcut', () => {
  test('modifiers come in one order', () => {
    expect(accelerator(press('Space', 'ca'))).toBe('Ctrl+Alt+Space')
    expect(accelerator(press('KeyE', 'msac'))).toBe('Ctrl+Alt+Shift+Super+E')
    expect(accelerator(press('Space', 'cas'))).toBe(DEFAULT_SHORTCUTS.translate)
  })
  test('reads the physical key, so a Korean input method does not matter', () => {
    const composing = { ...press('KeyR', 'ca'), key: 'Process' }
    expect(accelerator(composing)).toBe('Ctrl+Alt+R')
  })
  test('names of other keys', () => {
    expect(accelerator(press('Digit7', 'c'))).toBe('Ctrl+7')
    expect(accelerator(press('F9'))).toBe('F9')
    expect(accelerator(press('F24'))).toBe('F24')
    expect(accelerator(press('Numpad0', 'a'))).toBe('Alt+Numpad0')
    expect(accelerator(press('BracketLeft', 'm'))).toBe('Super+BracketLeft')
  })
  test('modifiers alone and language keys are not shortcuts', () => {
    for (const code of ['ControlLeft', 'AltRight', 'ShiftLeft', 'MetaLeft', 'Lang1', 'CapsLock', 'F25', '']) expect(accelerator(press(code, 'c'))).toBeNull()
    expect(heldModifiers(press('ShiftLeft', 'cs'))).toEqual(['Ctrl', 'Shift'])
  })
  test('key caps', () => {
    expect(keyCaps('Ctrl+Super+ArrowUp', 'windows')).toEqual(['Ctrl', 'Win', '↑'])
    expect(keyCaps('Super+Comma', 'linux')).toEqual(['Super', ','])
  })
})
