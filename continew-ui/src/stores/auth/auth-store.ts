import { createStore } from 'zustand/vanilla'

import {
  getUserInfo,
  login as loginRequest,
  logout as logoutRequest,
  socialLogin as socialLoginRequest
} from '@/lib/api/auth'
import type { UserInfoResp } from '@/lib/api/types'
import {
  getTenantId,
  clearSession,
  getAccessToken,
  getAuthGeneration,
  setSession,
  type SessionClearScope
} from '@/lib/auth-session'
import { assertGeneration, withSessionRequestLock } from '@/lib/http'
import { acceptProfileLocale, localeRevision } from '@/lib/i18n/locale'
import { t } from '@/lib/i18n/messages'
import { encryptByRsa } from '@/lib/crypto'

export type AuthStatus = 'anonymous' | 'authenticated'

export type LoginParams = {
  username: string
  password: string
  captcha?: string
  uuid?: string
  persist?: boolean
  /** Tenant code for multi-tenant login; empty means the default tenant. */
  tenantCode?: string
}

/** The provider's callback parameters (`code`, `state`, ...) plus its source key. */
export type SocialLoginParams = Record<string, unknown> & { source: string }

export type AuthState = {
  status: AuthStatus
  user: UserInfoResp | null
  permissions: string[]
  roles: string[]
  /**
   * True until the profile of a restored session has been fetched, successfully or not.
   *
   * It starts true whenever a token survived a reload, because `user` and `permissions`
   * are empty at that point and callers must not read them as "no permissions".
   */
  isLoadingUser: boolean
  login: (params: LoginParams) => Promise<void>
  socialLogin: (params: SocialLoginParams) => Promise<void>
  logout: () => Promise<void>
  clearLocalSession: (scope?: SessionClearScope) => void
  loadUser: (options?: { fresh?: boolean; silent?: boolean }) => Promise<void>
}

type LoadState = {
  generation: number
  promise: Promise<void>
}

const anonymousState = (): Pick<AuthState, 'status' | 'user' | 'permissions' | 'roles'> => ({
  status: 'anonymous',
  user: null,
  permissions: [],
  roles: []
})

export const createAuthStore = () => {
  let loadState: LoadState | null = null
  let loadToken = 0

  return createStore<AuthState>()((set, get) => {
    const establishSession = async (
      request: (signal: AbortSignal) => Promise<{ accessToken: string; tenantId?: string | number | null }>,
      persist?: boolean
    ) => {
      // Captured before queueing, so a session cleared while this login waits cannot commit.
      const previous = getAuthGeneration()
      const generation = await withSessionRequestLock(previous, async signal => {
        const session = await request(signal)
        assertGeneration(previous)
        setSession({ accessToken: session.accessToken, tenantId: session.tenantId, persist })
        set({ ...anonymousState(), isLoadingUser: true })
        return getAuthGeneration()
      })
      // Loading the profile may need a refresh, which must acquire its own cookie lock.
      assertGeneration(generation)
      // Flip to authenticated only once the profile loads; a failed profile fetch must not leave
      // a token behind that the shell would read as a signed-in session.
      try {
        await get().loadUser()
        assertGeneration(generation)
      } catch (error) {
        if (generation === getAuthGeneration()) get().clearLocalSession()
        throw error
      }
    }

    return {
      status: getAccessToken() ? 'authenticated' : 'anonymous',
      user: null,
      permissions: [],
      roles: [],
      // A restored token means the profile is still unknown, so a fresh page load must
      // wait for `loadUser` before painting anything that depends on permissions.
      isLoadingUser: getAccessToken() !== null,

      login: ({ username, password, captcha, uuid, persist, tenantCode }) =>
        establishSession(
          signal =>
            loginRequest(
              {
                clientId: import.meta.env.VITE_CLIENT_ID,
                authType: 'ACCOUNT',
                username,
                password: encryptByRsa(password),
                captcha,
                uuid
              },
              tenantCode,
              signal
            ),
          persist
        ),

      socialLogin: params =>
        establishSession(
          signal =>
            socialLoginRequest(
              {
                ...params,
                clientId: import.meta.env.VITE_CLIENT_ID,
                authType: 'SOCIAL'
              },
              signal
            ),
          true
        ),

      loadUser: (options = {}) => {
        if (!getAccessToken()) {
          loadToken += 1
          loadState = null
          set({ ...anonymousState(), isLoadingUser: false })
          return Promise.resolve()
        }

        const generation = getAuthGeneration()

        if (!options.fresh && loadState?.generation === generation) {
          return loadState.promise
        }

        const requestToken = ++loadToken
        set({ isLoadingUser: true })

        const revision = localeRevision()
        const tenant = getTenantId()
        const promise = getUserInfo(options.silent)
          .then(user => {
            if (generation !== getAuthGeneration() || requestToken !== loadToken || tenant !== getTenantId()) {
              return
            }

            if (user.id == null || !String(user.id).trim()) throw new Error(t('auth.profileLoadError'))
            const accepted = acceptProfileLocale(revision, String(user.id), tenant, user.locale)
            set({
              user: accepted ? user : { ...user, locale: get().user?.locale },
              permissions: user.permissions ?? [],
              roles: user.roles ?? [],
              status: 'authenticated'
            })
          })
          .finally(() => {
            if (requestToken !== loadToken) {
              return
            }

            loadState = null
            set({ isLoadingUser: false })
          })

        loadState = { generation, promise }
        return promise
      },

      clearLocalSession: scope => {
        clearSession(scope)
        loadToken += 1
        loadState = null
        set({ ...anonymousState(), isLoadingUser: false })
      },

      logout: () => {
        const revoked = logoutRequest()
        get().clearLocalSession()
        return revoked
      }
    }
  })
}

let sharedStore: ReturnType<typeof createAuthStore> | undefined

/** Router loaders and the provider must see the same profile, initialized after token hydration. */
export function getAuthStore() {
  return (sharedStore ??= createAuthStore())
}
