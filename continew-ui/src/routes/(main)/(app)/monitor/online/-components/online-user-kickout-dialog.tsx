import * as React from 'react'

import { useQueryClient } from '@tanstack/react-query'

import { LogOut } from 'lucide-react'

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogMedia,
  AlertDialogTitle
} from '@/components/ui/alert-dialog'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { t as translateNow } from '@/lib/i18n/messages'
import { kickoutOnlineUser, onlineUserKeys, type OnlineUserResp } from '@/lib/api/online'

interface OnlineUserKickoutDialogProps {
  /** The session being kicked out, or `null` before the first one is picked. */
  readonly user: OnlineUserResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function OnlineUserKickoutDialog({ user, open, onClose }: OnlineUserKickoutDialogProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const [isKicking, setIsKicking] = React.useState(false)
  const shownUser = useLastRecord(user)

  const sessionLabel = shownUser
    ? `${shownUser.nickname || shownUser.username}${shownUser.nickname ? `(${shownUser.username})` : ''}`
    : ''
  const shownTarget = shownUser?.ip ? `${sessionLabel}（IP ${shownUser.ip}）` : sessionLabel

  const handleKickout = async () => {
    if (user === null) {
      return
    }

    setIsKicking(true)

    try {
      await kickoutOnlineUser(user.sessionId)

      onClose()
      // The session disappears from every cached page, not just the current one.
      void queryClient.invalidateQueries({ queryKey: onlineUserKeys.all })
      toast.add({ title: translateNow('monitor.kicked'), type: 'success' })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsKicking(false)
    }
  }

  return (
    <AlertDialog
      open={open}
      onOpenChange={nextOpen => {
        // Closing mid-request would leave the call in flight with no way to report it.
        if (!nextOpen && !isKicking) {
          onClose()
        }
      }}
    >
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogMedia className="bg-destructive/10 text-destructive">
            <LogOut />
          </AlertDialogMedia>
          <AlertDialogTitle>{t('monitor.kickSession')}</AlertDialogTitle>
          <AlertDialogDescription>
            {shownUser ? t('monitor.kickNamed', { name: shownTarget }) : t('monitor.kickConfirm')}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={isKicking}>{t('crud.cancel')}</AlertDialogCancel>
          <AlertDialogAction variant="destructive" disabled={isKicking} onClick={() => void handleKickout()}>
            {isKicking ? (
              <>
                <Spinner />
                {t('monitor.signingOut')}
              </>
            ) : (
              t('monitor.forceSignOut')
            )}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
