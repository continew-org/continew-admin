import { toast } from '@/components/ui/toast'
import { updateLocale } from '@/lib/api/profile'
import { getAccessToken, getAuthGeneration } from '@/lib/auth-session'
import { ApiError } from '@/lib/http'
import { chooseAnonymousLocale, getLocaleState, saveAccountLocale, type Locale } from '@/lib/i18n/locale'
import { t } from '@/lib/i18n/messages'
import { getAuthStore } from './auth-store'

/** A timeout is not a rejection: read the authoritative profile rather than sending another write. */
export async function chooseLanguage(locale: Locale, anonymous = false) {
  if (getLocaleState().locale === locale) return
  if (anonymous) {
    if (getLocaleState().scope) return
    if (!chooseAnonymousLocale(locale)) toast.add({ title: t('locale.visitOnly'), type: 'warning' })
    return
  }
  if (!getAccessToken()) return
  const generation = getAuthGeneration()
  const store = getAuthStore()
  try {
    const changed = await saveAccountLocale(locale, updateLocale)
    if (changed && generation === getAuthGeneration()) {
      store.setState(({ user }) => ({ user: user ? { ...user, locale } : null }))
    }
  } catch (error) {
    if (generation !== getAuthGeneration() || (error instanceof ApiError && error.notified)) return
    if (error instanceof ApiError && error.unconfirmed) {
      toast.add({ title: t('locale.unconfirmed'), type: 'warning' })
      try {
        await store.getState().loadUser({ fresh: true, silent: true })
      } catch (readError) {
        if (generation === getAuthGeneration() && !(readError instanceof ApiError && readError.notified)) {
          toast.add({ title: t('locale.readFailed'), type: 'error' })
        }
      }
    } else {
      toast.add({ title: (error instanceof ApiError && error.serverMessage) || t('locale.unsaved'), type: 'error' })
    }
  }
}
