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
    let revocation: Promise<boolean> | undefined
    await endSession({
      clearAuthSession: () => {
        if (revokeOnServer)
          revocation = logout().then(
            () => true,
            () => false
          )
        else clearLocalSession()
      },
      resetTabs,
      navigate
    })
    if (revocation) {
      const confirmed = await revocation
      toast.add({
        title: t(confirmed ? 'login.signedOut' : 'login.localSignOut'),
        type: confirmed ? 'success' : 'warning'
      })
    }
  }
}
