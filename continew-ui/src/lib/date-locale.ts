import { enUS, zhCN } from 'react-day-picker/locale'

import { useI18n } from './i18n'

/** Calendar labels follow the UI without changing the dates sent to the API. */
export function useDateLocale() {
  return useI18n().locale === 'en-US' ? enUS : zhCN
}
