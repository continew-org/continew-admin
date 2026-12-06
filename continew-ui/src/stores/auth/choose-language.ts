import { toast } from '@/components/ui/toast'
import { chooseDeviceLocale, getLocale, type Locale } from '@/lib/i18n/locale'
import { t } from '@/lib/i18n/messages'

export function chooseLanguage(locale: Locale) {
  if (getLocale() === locale) return
  if (!chooseDeviceLocale(locale)) toast.add({ title: t('locale.visitOnly'), type: 'warning' })
}
