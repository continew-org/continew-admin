import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteSmsLog, smsLogKeys, type SmsLogResp } from '@/lib/api/sms-log'

interface SmsLogDeleteDialogProps {
  /** The log being deleted, or `null` before the first one is picked. */
  readonly log: SmsLogResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Confirms deleting one SMS log; the rows the backend protects never reach the dialog.
 */
export function SmsLogDeleteDialog({ log, open, onClose }: SmsLogDeleteDialogProps) {
  const { t } = useI18n()
  const shownLog = useLastRecord(log)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('sms.deleteLog')}
      description={shownLog?.phone ? t('sms.deleteLogNamed', { phone: shownLog.phone }) : t('sms.deleteLogConfirm')}
      disabled={!log}
      action={async () => {
        if (log) await deleteSmsLog(log.id)
      }}
      invalidateKeys={[smsLogKeys.all]}
    />
  )
}
