import { getLocaleState, resetAccountLocale } from './i18n/locale'
import { clearCachedMenu } from './menu-cache'
import { queryClient } from './query-client'

const ACCESS_TOKEN_KEY = 'continew.access-token'
const TENANT_ID_KEY = 'continew.tenant-id'
const OWNER_KEY = 'continew.session-owner'
const ACTIVE_PREFIX = 'continew.session-active.'
const REVOKED_PREFIX = 'continew.session-revoked.'
const activeKey = (sid: string) => `${ACTIVE_PREFIX}${sid}`
const revokedKey = (sid: string) => `${REVOKED_PREFIX}${sid}`
const ACTIVE = '1'
const INACTIVE = '0'
const REVOKED = '1'

export type SessionClearScope = 'tab' | 'session'

let accessToken: string | null = null
let tenantId: string | null = null
let authGeneration = 0
let remember: boolean | null = false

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

/**
 * Reserve the SID before publishing a remembered bearer or restoring a legacy one. The active
 * marker never overwrites the revocation marker: hydration and logout can interleave, and a
 * revocation written in that window must survive.
 */
function reserveRecovery(sid: string): boolean {
  try {
    const storage = window.localStorage
    if (storage.getItem(revokedKey(sid)) !== null) return false
    const state = storage.getItem(activeKey(sid))
    if (state === INACTIVE) return false
    if (state === null) storage.setItem(activeKey(sid), ACTIVE)
    return true
  } catch {
    return false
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
    if (sid && !reserveRecovery(sid)) return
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

/** Logout may still address the captured SID after local recovery has been disabled. */
export function matchesBrowserSession(sid: string | null): boolean {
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

/** Local markers can veto recovery; they never authenticate a cookie. */
export function ownsBrowserSession(token = accessToken): boolean {
  const sid = getSessionId(token)
  if (!sid) return false
  try {
    const storage = window.localStorage
    if (storage.getItem(revokedKey(sid)) !== null) return false
    const active = storage.getItem(activeKey(sid))
    if (active === INACTIVE) return false
    const memoryOnly = active === null && remember === null && getSessionId() === sid
    return (active === ACTIVE || memoryOnly) && matchesBrowserSession(sid)
  } catch {
    return false
  }
}

export function watchSessionOwner(onReplaced: () => void) {
  const checkOwner = () => {
    if (getAccessToken() && !ownsBrowserSession()) onReplaced()
  }
  const check = (event: StorageEvent) => {
    if (
      event.storageArea === window.localStorage &&
      (event.key === null ||
        event.key === OWNER_KEY ||
        event.key.startsWith(ACTIVE_PREFIX) ||
        event.key.startsWith(REVOKED_PREFIX))
    )
      checkOwner()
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
  if (remember !== null) writeStored(ACCESS_TOKEN_KEY, token, remember)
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
  const sid = getSessionId() ?? ''
  const reserved = !sid || reserveRecovery(sid)
  remember = reserved ? (next.persist ?? true) : null
  if (remember !== null) {
    writeStored(ACCESS_TOKEN_KEY, accessToken, remember)
    writeStored(TENANT_ID_KEY, tenantId, remember)
  }
  try {
    window.sessionStorage.setItem(OWNER_KEY, reserved ? sid : '')
    const storage = window.localStorage
    if (!reserved) {
      window.sessionStorage.removeItem(ACCESS_TOKEN_KEY)
      window.sessionStorage.removeItem(TENANT_ID_KEY)
      // A memory-only login must not leave the previous account's remembered bearer recoverable.
      storage.removeItem(ACCESS_TOKEN_KEY)
      storage.removeItem(TENANT_ID_KEY)
    }
    storage.setItem(OWNER_KEY, sid)
    // Once a different SID owns the browser, that owner already prevents restoring older SIDs.
    const keep = new Set([sid, storage.getItem(OWNER_KEY) ?? ''])
    for (let i = storage.length - 1; i >= 0; i--) {
      const key = storage.key(i)
      if (!key) continue
      const prefix = key.startsWith(ACTIVE_PREFIX)
        ? ACTIVE_PREFIX
        : key.startsWith(REVOKED_PREFIX)
          ? REVOKED_PREFIX
          : null
      if (prefix && !keep.has(key.slice(prefix.length))) storage.removeItem(key)
    }
  } catch {
    /* A tab without shared storage can still use its bearer. */
  }
}

/** Detaching a tab leaves the remembered login and its persistent menus available to peers. */
export function clearSession(scope: SessionClearScope = 'session') {
  const menuScope = getLocaleState().scope
  const previousToken = accessToken
  const previousId = getSessionId()
  const ownsPrevious = scope === 'session' && previousId !== null && matchesBrowserSession(previousId)
  if (ownsPrevious) {
    const storage = window.localStorage
    try {
      // Persist the tombstone before the queued cleanup: a tab closed right after navigating
      // must still prevent another tab from restoring this SID.
      storage.setItem(revokedKey(previousId), REVOKED)
    } catch {
      /* A full quota may reject a new key; the active marker and bearer removal still apply. */
    }
    try {
      // Overwriting an existing marker keeps the same byte size, so this also works at quota.
      if (storage.getItem(activeKey(previousId)) !== null) {
        storage.setItem(activeKey(previousId), INACTIVE)
      }
    } catch {
      /* A blocked store cannot persist the fallback marker. */
    }
    try {
      if (getSessionId(storage.getItem(ACCESS_TOKEN_KEY)) === previousId) {
        storage.removeItem(ACCESS_TOKEN_KEY)
        storage.removeItem(TENANT_ID_KEY)
      }
    } catch {
      /* A blocked store must not prevent this tab from signing out. */
    }
  }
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
    if (ownsPrevious && previousId) {
      try {
        // The synchronous write above can lose to a storage failure; repeat it once the lock
        // proves no recovery is in progress.
        storage.setItem(revokedKey(previousId), REVOKED)
        if (storage.getItem(activeKey(previousId)) !== null) {
          storage.setItem(activeKey(previousId), INACTIVE)
        }
      } catch {
        /* A blocked store cannot persist the marker; local state is already cleared. */
      }
    }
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
