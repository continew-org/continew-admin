import { http } from '@/lib/http'

/**
 * One row of `GET /auth/sessions`: a login session of the signed-in user. Unlike the
 * admin-side online-user row it carries no username or tenant, and `current` marks the
 * session sending the request, which the backend refuses to revoke.
 */
export interface MySessionResp {
  sessionId: string
  current: boolean
  clientId: string
  clientType: string
  ip: string
  address: string
  browser: string
  os: string
  loginTime: string
  lastActiveTime: string | null
  activeTimeExact: boolean | null
  sessionExpireTime: string | null
  online: boolean | null
  idleExpired: boolean | null
}

/** Lists the signed-in user's valid login sessions, newest login first. */
export function listMySessions(signal?: AbortSignal) {
  return http.get<MySessionResp[]>('/auth/sessions', { signal })
}

/** Revokes one of the signed-in user's sessions; the backend rejects revoking the current one. */
export function revokeMySession(sessionId: string) {
  return http.del<void>(`/auth/sessions/${encodeURIComponent(sessionId)}`)
}

/** Revokes every session of the signed-in user except the current one. */
export function revokeOtherSessions() {
  return http.del<number>('/auth/sessions/others')
}

export { mySessionKeys } from '@/lib/query-keys'
