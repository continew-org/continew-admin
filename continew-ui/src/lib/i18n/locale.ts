export const LOCALES = ['zh-CN', 'en-US'] as const
export type Locale = (typeof LOCALES)[number]
export const LOCALE_NAMES: Record<Locale, string> = { 'zh-CN': '简体中文', 'en-US': 'English' }
export const ANONYMOUS_LOCALE_KEY = 'continew.locale.anonymous'

export function normalizeLocale(value?: string | null): Locale | undefined {
  switch (value?.trim().toLowerCase().replace('_', '-')) {
    case 'zh':
    case 'zh-cn':
      return 'zh-CN'
    case 'en':
    case 'en-us':
      return 'en-US'
    default:
      return undefined
  }
}

/** The browser may list regional variants that the API does not accept as explicit preferences. */
export function anonymousLocale(stored: string | null, languages: readonly string[]): Locale {
  return normalizeLocale(stored) ?? languages.map(tag => normalizeLocale(tag.split(/[-_]/)[0])).find(Boolean) ?? 'zh-CN'
}

export interface LocaleScope {
  readonly owner: string
  readonly tenant: string | null
  readonly locale: Locale
}

interface LocaleState {
  readonly locale: Locale
  readonly scope: LocaleScope | null
  readonly saving: boolean
}

let anonymous: Locale = 'zh-CN'
let snapshot: LocaleState = { locale: anonymous, scope: null, saving: false }
let revision = 0
const listeners = new Set<() => void>()

export const getLocaleState = () => snapshot
export const getLocale = () => snapshot.locale
export const localeRevision = () => revision
export function subscribeLocale(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

function publish(scope: LocaleScope | null, saving = false) {
  const locale = scope?.locale ?? anonymous
  snapshot = { locale, scope, saving }
  if (typeof document !== 'undefined') document.documentElement.lang = locale
  listeners.forEach(listener => listener())
}

export function initializeLocale() {
  let stored: string | null = null
  try {
    stored = window.localStorage.getItem(ANONYMOUS_LOCALE_KEY)
  } catch {
    /* Storage is optional. */
  }
  anonymous = anonymousLocale(stored, navigator.languages?.length ? navigator.languages : [navigator.language])
  resetAccountLocale()
}

/** Returns false when the choice could only be kept in memory. Never writes an account preference. */
export function chooseAnonymousLocale(locale: Locale): boolean {
  if (snapshot.scope) return false
  anonymous = locale
  publish(null)
  try {
    window.localStorage.setItem(ANONYMOUS_LOCALE_KEY, locale)
    return true
  } catch {
    return false
  }
}

export function resetAccountLocale() {
  revision++
  publish(null)
}

/** A profile read started before or during a save cannot supersede the user's newer choice. */
export function acceptProfileLocale(ticket: number, owner: string, tenant: string | null, saved?: string | null) {
  if (revision !== ticket || snapshot.saving) return false
  const locale = normalizeLocale(saved) ?? anonymous
  if (snapshot.scope?.owner !== owner || snapshot.scope.tenant !== tenant || snapshot.locale !== locale) {
    revision++
    publish({ owner, tenant, locale })
  }
  return true
}

/** Shared single-flight save for all entry points. A replaced session owns neither success nor failure. */
export async function saveAccountLocale(locale: Locale, save: (locale: Locale) => Promise<void>): Promise<boolean> {
  const { scope, saving } = snapshot
  if (!scope || saving || scope.locale === locale) return false
  const ticket = ++revision
  publish(scope, true)
  try {
    await save(locale)
  } catch (error) {
    if (ticket !== revision) return false
    revision++
    publish(scope)
    throw error
  }
  if (ticket !== revision) return false
  revision++
  publish({ ...scope, locale })
  return true
}
