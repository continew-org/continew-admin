import { useSyncExternalStore } from 'react'

import { getLocaleState, subscribeLocale } from './locale'
import { translator } from './messages'

const translators = { 'zh-CN': translator('zh-CN'), 'en-US': translator('en-US') }

/** Subscribe at the rendering boundary; the translator is stable until the locale changes. */
export function useI18n() {
  const state = useSyncExternalStore(subscribeLocale, getLocaleState, getLocaleState)
  return { ...state, t: translators[state.locale] }
}
