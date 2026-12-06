import { useI18n } from '@/lib/i18n'
import { messages, type MessageKey } from '@/lib/i18n/messages'
import { FieldError } from '@/components/ui/field'

type ValidationKey = Extract<MessageKey, `validation.${string}`>

function isValidationKey(message: string): message is ValidationKey {
  return message.startsWith('validation.') && Object.hasOwn(messages, message)
}

/** Only locally produced schema issues belong here; API messages are displayed verbatim. */
export function LocalFieldError({
  id,
  errors,
  formatError
}: {
  id?: string
  errors: Array<{ message?: string } | undefined>
  formatError?: (code: string) => string | undefined
}) {
  const { t } = useI18n()
  return (
    <FieldError
      id={id}
      errors={errors.map(error => {
        if (!error?.message) return error
        if (isValidationKey(error.message)) return { message: t(error.message) }
        const formatted = formatError?.(error.message)
        return formatted === undefined ? error : { message: formatted }
      })}
    />
  )
}
