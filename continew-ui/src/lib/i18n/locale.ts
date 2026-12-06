export const LOCALES = ['zh-CN', 'en-US'] as const
export type Locale = (typeof LOCALES)[number]
export const LOCALE_NAMES: Record<Locale, string> = { 'zh-CN': '简体中文', 'en-US': 'English' }
export const DEVICE_LOCALE_KEY = 'continew.locale'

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

/** The stored device choice wins; otherwise the first supported browser language, then Simplified Chinese. */
export function initialLocale(stored: string | null, languages: readonly string[]): Locale {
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
}

let device: Locale = 'zh-CN'
let snapshot: LocaleState = { locale: device, scope: null }
const listeners = new Set<() => void>()

export const getLocaleState = () => snapshot
export const getLocale = () => snapshot.locale
export function subscribeLocale(listener: () => void) {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

function publish(scope: LocaleScope | null) {
  snapshot = { locale: scope?.locale ?? device, scope }
  if (typeof document !== 'undefined') document.documentElement.lang = snapshot.locale
  listeners.forEach(listener => listener())
}

export function initializeLocale() {
  let stored: string | null = null
  try {
    stored = window.localStorage.getItem(DEVICE_LOCALE_KEY)
  } catch {
    /* Storage is optional. */
  }
  device = initialLocale(stored, navigator.languages?.length ? navigator.languages : [navigator.language])
  publish(null)
}

/** Keeps the choice in memory when storage is unavailable, so only this visit changes language. */
export function chooseDeviceLocale(locale: Locale): boolean {
  device = locale
  const { scope } = snapshot
  publish(scope ? { ...scope, locale } : null)
  try {
    window.localStorage.setItem(DEVICE_LOCALE_KEY, locale)
    return true
  } catch {
    return false
  }
}

/** Partitions menu and dictionary cache by the signed-in account while keeping the device language. */
export function enterAccountScope(owner: string, tenant: string | null) {
  const { scope } = snapshot
  if (scope?.owner === owner && scope.tenant === tenant && scope.locale === device) return
  publish({ owner, tenant, locale: device })
}

export function leaveAccountScope() {
  if (snapshot.scope === null) return
  publish(null)
}
