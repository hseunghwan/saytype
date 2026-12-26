import type { Lang } from '../strings'

const SPOKEN = (
  'en zh ko ja es fr de pt ru it nl tr pl uk id ms vi th ar hi af am as az ba be bg bn bo br bs ca cs cy da el et eu fa fi fo gl gu ' +
  'ha haw he hr ht hu hy is jw ka kk km kn la lb ln lo lt lv mg mi mk ml mn mr mt my ne nn no oc pa ps ro sa sd si sk sl sn so sq sr su ' +
  'sv sw ta te tg tk tl tt ur uz yi yo yue'
).split(' ')

const TRANSLATABLE = 'en zh ja ko fr de es pt ru ar hi th vi it nl tr pl uk id ms'.split(' ')

export const VARIANTS: Record<string, string[]> = {
  en: ['en-US', 'en-GB', 'en-AU', 'en-CA'],
  zh: ['zh-CN', 'zh-HK', 'zh-TW'],
  es: ['es-MX', 'es-ES', 'es-US'],
  fr: ['fr-FR', 'fr-CA'],
  pt: ['pt-PT', 'pt-BR'],
}

export interface LanguageOption { code: string; name: string; nativeName: string }

// Whisper calls Javanese "jw".
const tag = (code: string) => (code === 'jw' ? 'jv' : code)
const titled = (name: string, locale: string) => name.charAt(0).toLocaleUpperCase(locale) + name.slice(1)

export function languageName(code: string, lang: Lang): string {
  return titled(new Intl.DisplayNames([lang], { type: 'language' }).of(tag(code)) ?? code, lang)
}

export function variantName(variant: string, lang: Lang): string {
  const [base, region = ''] = variant.split('-')
  const place = new Intl.DisplayNames([lang], { type: 'region' }).of(region) ?? region
  return base === 'zh' ? `${place} · ${region === 'CN' ? '简体' : '繁體'}` : place
}

export const spokenLanguages = (lang: Lang) => options(SPOKEN, lang)
export const translationLanguages = (lang: Lang) => options(TRANSLATABLE, lang)

function options(codes: string[], lang: Lang): LanguageOption[] {
  return codes.map((code) => ({
    code,
    name: languageName(code, lang),
    nativeName: titled(new Intl.DisplayNames([tag(code), lang], { type: 'language' }).of(tag(code)) ?? code, tag(code)),
  }))
}

export function matchesLanguage(option: LanguageOption, query: string): boolean {
  const needle = query.trim().toLowerCase()
  const english = languageName(option.code, 'en')
  return [option.name, option.nativeName, english].some((name) => name.toLowerCase().includes(needle)) || option.code === needle
}
