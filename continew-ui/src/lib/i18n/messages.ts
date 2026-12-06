import { getLocale, type Locale } from './locale'
import { analysis } from './resources/analysis'
import { app } from './resources/app'
import { auth } from './resources/auth'
import { client } from './resources/client'
import { common } from './resources/common'
import { config } from './resources/config'
import { crud } from './resources/crud'
import { dataRule } from './resources/data-rule'
import { date } from './resources/date'
import { dept } from './resources/dept'
import { dict } from './resources/dict'
import { editor } from './resources/editor'
import { file } from './resources/file'
import { job } from './resources/job'
import { menu } from './resources/menu'
import { message } from './resources/message'
import { monitor } from './resources/monitor'
import { notice } from './resources/notice'
import { preferences } from './resources/preferences'
import { profile } from './resources/profile'
import { role } from './resources/role'
import { shell } from './resources/shell'
import { sms } from './resources/sms'
import { storage } from './resources/storage'
import { tenant } from './resources/tenant'
import { user } from './resources/user'
import { validation } from './resources/validation'
import { workplace } from './resources/workplace'

/** Product copy only. Never use server messages, menu titles or user input as resource keys. */
export const messages = {
  ...analysis,
  ...app,
  ...auth,
  ...client,
  ...common,
  ...config,
  ...crud,
  ...dataRule,
  ...date,
  ...dept,
  ...dict,
  ...editor,
  ...file,
  ...job,
  ...menu,
  ...message,
  ...monitor,
  ...notice,
  ...preferences,
  ...profile,
  ...role,
  ...shell,
  ...sms,
  ...storage,
  ...tenant,
  ...user,
  ...validation,
  ...workplace
} as const satisfies Record<string, readonly [zhCN: string, enUS: string]>
export type MessageKey = keyof typeof messages
type Placeholders<S extends string> = S extends `${string}{${infer Name}}${infer Rest}`
  ? Name | Placeholders<Rest>
  : never
/** Resource keys that can label an option without interpolation. */
export type LabelKey = {
  [K in MessageKey]: Placeholders<(typeof messages)[K][0]> extends never ? K : never
}[MessageKey]

type Args<K extends MessageKey> = [Placeholders<(typeof messages)[K][0]>] extends [never]
  ? []
  : [Record<Placeholders<(typeof messages)[K][0]>, string | number>]

export function translate<K extends MessageKey>(locale: Locale, key: K, ...args: Args<K>): string {
  const text = messages[key][locale === 'zh-CN' ? 0 : 1]
  const vars: Record<string, string | number> | undefined = args[0]
  return vars ? text.replace(/\{(\w+)\}/g, (_, name: string) => String(vars[name])) : text
}

/** Non-React consumers read the language when the event occurs, not at module initialization. */
export function t<K extends MessageKey>(key: K, ...args: Args<K>): string {
  return translate(getLocale(), key, ...args)
}

export type Translator = ReturnType<typeof translator>

export function translator(locale: Locale) {
  return <K extends MessageKey>(key: K, ...args: Args<K>) => translate(locale, key, ...args)
}
