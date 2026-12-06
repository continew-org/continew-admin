import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteSmsConfigs, type SmsConfigResp } from '@/lib/api/sms'
import { smsKeys } from '@/lib/query-keys'

interface SmsDeleteDialogProps {
  readonly sms: SmsConfigResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function SmsDeleteDialog({ sms, open, onClose }: SmsDeleteDialogProps) {
  const { t } = useI18n()
  // Keep the config named after the dialog starts closing and `sms` is already null.
  const shownSms = useLastRecord(sms)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('sms.delete')}
      description={t('sms.deleteNamed', { name: shownSms?.name ?? '' })}
      disabled={!sms}
      action={async () => {
        if (sms) await deleteSmsConfigs([sms.id])
      }}
      invalidateKeys={[smsKeys.all]}
      successMessage={t('config.deleted')}
    />
  )
}
