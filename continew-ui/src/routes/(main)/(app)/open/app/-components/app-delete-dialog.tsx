import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { appKeys, deleteApp, type AppResp } from '@/lib/api/app'

import { appLabel } from './app-display'

interface AppDeleteDialogProps {
  /** The app being deleted, or `null` before one is selected. */
  readonly app: AppResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function AppDeleteDialog({ app, open, onClose }: AppDeleteDialogProps) {
  const { t } = useI18n()
  const shownApp = useLastRecord(app)
  const shownLabel = appLabel(shownApp)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('app.delete')}
      description={shownApp ? t('app.deleteNamed', { name: shownLabel }) : t('app.confirmDelete')}
      disabled={!app}
      action={async () => {
        if (app) await deleteApp(app.id)
      }}
      invalidateKeys={[appKeys.all]}
    />
  )
}
