import { TypeBadge } from '@/components/data-badge'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { MessageType } from '@/lib/api/message'

export function messageTypeLabel(type: MessageType, t: Translator): string {
  return t(type === 2 ? 'shell.securityMessage' : 'shell.systemMessage')
}

/** Matches the backend colours: system messages use the primary tone, security ones a warning. */
export function MessageTypeBadge({ type }: { type: MessageType }) {
  const { t } = useI18n()
  return <TypeBadge tone={type === 2 ? 'amber' : 'blue'} label={messageTypeLabel(type, t)} />
}

/** The dot in front of an unread title; read rows keep the gap so titles stay aligned. */
export function UnreadDot({ unread }: { unread: boolean }) {
  return <span className={unread ? 'size-1.5 shrink-0 rounded-full bg-destructive' : 'size-1.5 shrink-0'} />
}
