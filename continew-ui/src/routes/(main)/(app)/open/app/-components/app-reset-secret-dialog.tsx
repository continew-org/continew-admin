import * as React from 'react'

import { useQueryClient } from '@tanstack/react-query'
import { RotateCcw } from 'lucide-react'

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
import { appKeys, type AppResp, resetAppSecret } from '@/lib/api/app'

import { appLabel } from './app-display'

interface AppResetSecretDialogProps {
  readonly app: AppResp | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onSuccess?: (app: AppResp) => void
}

export function AppResetSecretDialog({ app, open, onClose, onSuccess }: AppResetSecretDialogProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const [isResetting, setIsResetting] = React.useState(false)
  const shownApp = useLastRecord(app)
  const shownLabel = appLabel(shownApp)

  const handleReset = async () => {
    if (app === null) {
      return
    }

    setIsResetting(true)
    try {
      await resetAppSecret(app.id)

      await queryClient.invalidateQueries({ queryKey: appKeys.secret(app.id) })
      toast.add({ title: translateNow('app.keyReset'), type: 'success' })
      onClose()
      onSuccess?.(app)
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsResetting(false)
    }
  }

  return (
    <AlertDialog
      open={open}
      onOpenChange={nextOpen => {
        if (!nextOpen && !isResetting) {
          onClose()
        }
      }}
    >
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogMedia className="bg-amber-500/10 text-amber-600 dark:text-amber-400">
            <RotateCcw />
          </AlertDialogMedia>
          <AlertDialogTitle>{t('app.resetApplicationKey')}</AlertDialogTitle>
          <AlertDialogDescription>
            {shownApp ? t('app.resetNamed', { name: shownLabel }) : t('app.resetConfirm')}
          </AlertDialogDescription>
        </AlertDialogHeader>

        <AlertDialogFooter>
          <AlertDialogCancel disabled={isResetting}>{t('crud.cancel')}</AlertDialogCancel>
          <AlertDialogAction
            variant="destructive"
            disabled={isResetting}
            onClick={() => void handleReset()}
            className="bg-amber-600 text-white hover:bg-amber-700 dark:bg-amber-600 dark:hover:bg-amber-700"
          >
            {isResetting ? (
              <>
                <Spinner />
                {t('app.resetting')}
              </>
            ) : (
              t('app.confirmReset')
            )}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
