import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { dataRuleKeys } from '@/lib/query-keys'
import { roleKeys } from '@/lib/api/role'
import { type DataRuleResp, deleteDataRules } from '@/lib/api/data-rule'
import { useI18n } from '@/lib/i18n'

interface DataRuleDeleteDialogProps {
  readonly rule: DataRuleResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function DataRuleDeleteDialog({ rule, open, onClose }: DataRuleDeleteDialogProps) {
  const { t } = useI18n()
  const shownRule = useLastRecord(rule)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('dataRule.deleteTitle')}
      description={
        shownRule ? t('dataRule.confirmDelete', { name: shownRule.name }) : t('dataRule.confirmDeleteUnknown')
      }
      disabled={!rule}
      action={async () => {
        if (rule) await deleteDataRules([rule.id])
      }}
      invalidateKeys={[dataRuleKeys.all, roleKeys.all]}
      successMessage={t('dataRule.deleted')}
    />
  )
}
