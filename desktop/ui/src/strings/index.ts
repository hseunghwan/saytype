import type { Settings } from '../api'
import { en, type Strings } from './en'
import { ko } from './ko'

export type { Strings }
export type Lang = 'en' | 'ko'

const TABLES: Record<Lang, Strings> = { en, ko }

export const strings = (lang: Lang) => TABLES[lang]

export function uiLang(settings: Settings, system = navigator.language): Lang {
  return settings.uiLanguage ?? (system.toLowerCase().startsWith('ko') ? 'ko' : 'en')
}
