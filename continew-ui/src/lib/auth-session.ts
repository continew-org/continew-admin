import { getLocaleState, resetAccountLocale } from './i18n/locale'
import { clearCachedMenu } from './menu-cache'
import { queryClient } from './query-client'

const ACCESS_TOKEN_KEY = 'continew.access-token'
const TENANT_ID_KEY = 'continew.tenant-id'
const OWNER_KEY = 'continew.session-owner'

export type SessionClearScope = 'tab' | 'session'

let accessToken: string | null = null
let tenantId: string | null = null
let authGeneration = 0
let remember = false

const toTenantId = (value: string | number | null | undefined) =>
  value === null || value === undefined ? null : String(value)

function writeStored(key: string, value: string | null, persist?: boolean) {
  try {
    if (value === null) {
      window.localStorage.removeItem(key)
      window.sessionStorage.removeItem(key)
      return
    }

    const target = persist ? window.localStorage : window.sessionStorage
    const other = persist ? window.sessionStorage : window.localStorage
    target.setItem(key, value)
    other.removeItem(key)
  } catch (error) {
    if (import.meta.env.DEV) {
      console.error('[auth-session] Failed to persist session value:', error)
    }
  }
}

/** A new tab may restore a remembered login; an existing tab may only restore its own. */
export function hydrateSession() {
  accessToken = null
  tenantId = null
  try {
    const { localStorage, sessionStorage } = window
    remember = sessionStorage.getItem(ACCESS_TOKEN_KEY) === null
    const storage = remember ? localStorage : sessionStorage
    const stored = storage.getItem(ACCESS_TOKEN_KEY)
    const sid = getSessionId(stored)
    const tab = sessionStorage.getItem(OWNER_KEY)
    const shared = localStorage.getItem(OWNER_KEY)
    if (!stored || tab === '' || (tab !== null && tab !== sid) || (shared !== null && shared !== sid)) return
    accessToken = stored
    tenantId = storage.getItem(TENANT_ID_KEY)
    if (sid) sessionStorage.setItem(OWNER_KEY, sid)
  } catch {
    /* A blocked store cannot restore a previous login. */
  }
}

/** Serialize shared cookie and storage changes, including consumption of the response body. */
export function withSessionLock<T>(work: () => Promise<T>, signal?: AbortSignal): Promise<T> {
  return navigator.locks ? navigator.locks.request('continew.session-cookie', { signal }, work) : work()
}

/** The shared marker is a veto, never proof that a refresh credential belongs to this tab. */
export function ownsBrowserSession(token = accessToken): boolean {
  const sid = getSessionId(token)
  if (!sid) return false
  try {
    const shared = window.localStorage.getItem(OWNER_KEY)
    return shared === null
      ? getSessionId(
          window.localStorage.getItem(ACCESS_TOKEN_KEY) ?? window.sessionStorage.getItem(ACCESS_TOKEN_KEY)
        ) === sid
      : shared === sid
  } catch {
    return false
  }
}

export function watchSessionOwner(onReplaced: () => void) {
  const checkOwner = () => {
    if (getAccessToken() && !ownsBrowserSession()) onReplaced()
  }
  const check = (event: StorageEvent) => {
    if (event.storageArea === window.localStorage && (event.key === OWNER_KEY || event.key === null)) checkOwner()
  }
  window.addEventListener('storage', check)
  checkOwner()
  return () => window.removeEventListener('storage', check)
}

export function getAccessToken(): string | null {
  return accessToken
}

export function getTenantId(): string | null {
  return tenantId
}

export function getSessionId(token = accessToken): string | null {
  const payload = token?.split('.')[1]

  if (!payload) {
    return null
  }

  try {
    const claims = JSON.parse(atob(payload.replace(/-/g, '+').replace(/_/g, '/'))) as { sid?: unknown }
    return typeof claims.sid === 'string' ? claims.sid : null
  } catch {
    return null
  }
}

/** Increments whenever the session is replaced or cleared. */
export function getAuthGeneration(): number {
  return authGeneration
}

export function setAccessToken(token: string) {
  accessToken = token
  writeStored(ACCESS_TOKEN_KEY, token, remember)
}

function discardSessionQueries() {
  // clear() destroys active queries (including their retryers) before a new identity can subscribe.
  queryClient.clear()
  authGeneration += 1
  resetAccountLocale()
}

export function setSession(next: { accessToken: string; tenantId?: string | number | null; persist?: boolean }) {
  discardSessionQueries()
  accessToken = next.accessToken
  tenantId = toTenantId(next.tenantId)
  remember = next.persist ?? true
  writeStored(ACCESS_TOKEN_KEY, accessToken, remember)
  writeStored(TENANT_ID_KEY, tenantId, remember)
  try {
    const sid = getSessionId() ?? ''
    window.sessionStorage.setItem(OWNER_KEY, sid)
    window.localStorage.setItem(OWNER_KEY, sid)
  } catch {
    /* A tab without shared storage can still use its bearer. */
  }
}

/** Detaching a tab leaves the remembered login and its persistent menus available to peers. */
export function clearSession(scope: SessionClearScope = 'session') {
  const menuScope = getLocaleState().scope
  const previousToken = accessToken
  const previousId = getSessionId()
  accessToken = null
  tenantId = null
  discardSessionQueries()
  try {
    if (previousToken) window.sessionStorage.setItem(OWNER_KEY, '')
    window.sessionStorage.removeItem(ACCESS_TOKEN_KEY)
    window.sessionStorage.removeItem(TENANT_ID_KEY)
  } catch {
    /* Clearing the in-memory session does not require browser storage. */
  }
  if (scope === 'tab' || !previousToken) return
  void withSessionLock(async () => {
    const storage = window.localStorage
    const owner = storage.getItem(OWNER_KEY)
    const stored = storage.getItem(ACCESS_TOKEN_KEY)
    if (owner && owner !== previousId) return
    if (stored && stored !== previousToken && (!previousId || getSessionId(stored) !== previousId)) return
    clearCachedMenu(menuScope)
    if (previousId && owner === previousId) storage.setItem(OWNER_KEY, '')
    storage.removeItem(ACCESS_TOKEN_KEY)
    storage.removeItem(TENANT_ID_KEY)
  }).catch(() => undefined)
}
