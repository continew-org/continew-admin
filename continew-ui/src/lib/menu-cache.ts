import type { RouteResp } from './api/types'
import { LOCALES, type LocaleScope } from './i18n/locale'
import { getLocalStorageJson, removeLocalStorageValue, setLocalStorageJson } from './local-storage'

const PREFIX = 'continew.menu-cache.v2.'
export const MENU_QUERY_KEY = ['auth', 'menu'] as const
type Envelope = LocaleScope & { routes: RouteResp[] }

export function menuQueryKey(scope: LocaleScope | null) {
  return [...MENU_QUERY_KEY, scope?.owner ?? null, scope?.tenant ?? null, scope?.locale ?? null] as const
}

function storageKey(scope: LocaleScope) {
  return PREFIX + JSON.stringify([scope.owner, scope.tenant, scope.locale])
}

/** An unowned legacy array cannot identify whose route permissions it contains. */
export function getCachedMenu(scope: LocaleScope | null): RouteResp[] | null {
  if (!scope) return null
  const entry = getLocalStorageJson<Envelope>(storageKey(scope))
  return entry?.owner === scope.owner &&
    entry.tenant === scope.tenant &&
    entry.locale === scope.locale &&
    Array.isArray(entry.routes)
    ? entry.routes
    : null
}

export function setCachedMenu(scope: LocaleScope, routes: RouteResp[]) {
  setLocalStorageJson(storageKey(scope), { ...scope, routes } satisfies Envelope)
}

/** Logout only drops its owner; editing shared menus invalidates all stored display projections. */
export function clearCachedMenu(scope?: LocaleScope | null) {
  if (scope === null) return
  if (scope) {
    for (const locale of LOCALES) removeLocalStorageValue(storageKey({ ...scope, locale }))
    return
  }
  try {
    const storage = window.localStorage
    for (let i = storage.length - 1; i >= 0; i--) {
      const key = storage.key(i)
      if (key?.startsWith(PREFIX)) removeLocalStorageValue(key)
    }
  } catch {
    /* Storage is optional. */
  }
}
