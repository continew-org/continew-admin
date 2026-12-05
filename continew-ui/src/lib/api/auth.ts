import type { Locale } from '@/lib/i18n/locale'
import { http, revokeBrowserSession } from '@/lib/http'

import type {
  AccountLoginReq,
  LoginResp,
  RouteResp,
  SocialAuthAuthorizeResp,
  SocialLoginReq,
  UserInfoResp
} from './types'

/**
 * Logs in with an account.
 *
 * The password must already be RSA encrypted (see `@/lib/crypto`), and the caller
 * handles failures so it can refresh the captcha.
 */
export function login(req: AccountLoginReq, tenantCode?: string, signal?: AbortSignal) {
  return http.post<LoginResp>('/auth/login', req, {
    headers: tenantCode ? { 'X-Tenant-Code': tenantCode } : undefined,
    signal,
    skipAuthRefresh: true,
    silent: true
  })
}

/** Returns the provider URL that starts a third-party login. */
export function socialAuthorize(source: string) {
  return http.get<SocialAuthAuthorizeResp>(`/auth/${source}`, {
    skipAuthRefresh: true,
    silent: true
  })
}

/** Completes a third-party login with the query the provider redirected back with. */
export function socialLogin(req: SocialLoginReq, signal?: AbortSignal) {
  return http.post<LoginResp>('/auth/login', req, {
    signal,
    skipAuthRefresh: true,
    silent: true
  })
}

/** When the shared cookie is not ours, address only the session bound to this tab's bearer. */
export const logout = revokeBrowserSession

/** Returns the current user with its permissions, roles and department. */
export function getUserInfo(silent = false) {
  return http.get<UserInfoResp>('/auth/user/info', { silent })
}

/** Returns the menu tree the current user is allowed to see. */
export function getUserRoutes(locale: Locale, signal?: AbortSignal) {
  return http.get<RouteResp[]>('/auth/user/route', { signal, query: { locale }, silent: true })
}
