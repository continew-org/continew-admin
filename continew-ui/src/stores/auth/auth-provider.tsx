import { createContext, use, useEffect, useRef } from 'react'

import { watchSessionOwner, type SessionClearScope } from '@/lib/auth-session'
import { useNavigate, useRouter } from '@tanstack/react-router'
import { type StoreApi, useStore } from 'zustand'

import { toast } from '@/components/ui/toast'
import { t } from '@/lib/i18n/messages'
import { endSession } from '@/lib/end-session'
import { setForbiddenHandler, setSessionExpiredHandler } from '@/lib/http'
import { useTabsStore } from '@/stores/tabs'

import { getAuthStore, type AuthState } from './auth-store'

const AuthStoreContext = createContext<StoreApi<AuthState> | null>(null)

/** Bind HTTP expiry and owner changes to this tab's auth store and login redirect. */
export function bindSessionExpiry(navigate: ReturnType<typeof useNavigate>, resetTabs: () => void, href: () => string) {
  const expire = (message: string, scope: SessionClearScope = 'session') => {
    toast.add({ title: message, type: 'error' })
    void endSession({
      clearAuthSession: () => getAuthStore().getState().clearLocalSession(scope),
      resetTabs,
      navigate,
      redirect: href()
    }).catch(() => undefined)
  }
  setSessionExpiredHandler(expire)
  const unwatch = watchSessionOwner(() => expire(t('http.changed'), 'tab'))
  return () => {
    unwatch()
    setSessionExpiredHandler(null)
  }
}

export function AuthStoreProvider({ children }: { children: React.ReactNode }) {
  const store = getAuthStore()
  const navigate = useNavigate()
  const router = useRouter()
  const resetTabs = useTabsStore(state => state.resetTabs)
  const passwordExpiryNotified = useRef(false)

  useEffect(() => {
    const checkExpiry = (state: AuthState) => {
      if (!state.user) passwordExpiryNotified.current = false
      if (!state.user?.pwdExpired || passwordExpiryNotified.current) {
        return
      }

      passwordExpiryNotified.current = true
      toast.add({ title: t('auth.passwordExpired'), type: 'warning' })
      void navigate({ to: '/dashboard/profile', replace: true })
    }
    // The route guard may have restored the profile before the provider mounted.
    checkExpiry(store.getState())
    return store.subscribe(checkExpiry)
  }, [navigate, store])

  useEffect(() => {
    const unbind = bindSessionExpiry(navigate, resetTabs, () => router.state.location.href)

    setForbiddenHandler(() => {
      if (router.state.location.pathname === '/unauthorized') {
        return
      }

      void navigate({ to: '/unauthorized', replace: true })
    })

    return () => {
      unbind()
      setForbiddenHandler(null)
    }
  }, [navigate, resetTabs, router])

  return <AuthStoreContext.Provider value={store}>{children}</AuthStoreContext.Provider>
}

export function useAuthStore<T>(selector: (state: AuthState) => T): T {
  const store = use(AuthStoreContext)
  if (!store) throw new Error('Missing AuthStoreProvider')
  return useStore(store, selector)
}
