import { useNavigate } from '@tanstack/react-router'

import { t } from '@/lib/i18n/messages'
import { toast } from '@/components/ui/toast'
import { endSession } from '@/lib/end-session'
import { LOCK_SCREEN_KEY } from '@/lib/constants'
import { useAuthStore } from '@/stores/auth/auth-provider'
import { useTabsStore } from '@/stores/tabs'

interface LogoutOptions {
  revokeOnServer?: boolean
}

export function useLogout() {
  const navigate = useNavigate()
  const logout = useAuthStore(state => state.logout)
  const clearLocalSession = useAuthStore(state => state.clearLocalSession)
  const resetTabs = useTabsStore(state => state.resetTabs)

  return async ({ revokeOnServer = true }: LogoutOptions = {}) => {
    // A lock set by this user must not greet the next one who signs in on this tab.
    sessionStorage.removeItem(LOCK_SCREEN_KEY)
    try {
      await endSession({
        clearAuthSession: revokeOnServer ? logout : clearLocalSession,
        resetTabs,
        navigate
      })
    } finally {
      if (revokeOnServer) toast.add({ title: t('login.signedOut'), type: 'success' })
    }
  }
}
