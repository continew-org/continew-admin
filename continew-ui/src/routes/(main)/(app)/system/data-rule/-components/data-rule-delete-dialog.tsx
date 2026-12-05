import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { dataRuleKeys } from '@/lib/query-keys'
import { roleKeys } from '@/lib/api/role'
import { type DataRuleResp, deleteDataRules } from '@/lib/api/data-rule'

interface DataRuleDeleteDialogProps {
  readonly rule: DataRuleResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function DataRuleDeleteDialog({ rule, open, onClose }: DataRuleDeleteDialogProps) {
  const shownRule = useLastRecord(rule)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除数据规则"
      description={
        shownRule
          ? `确定要删除规则「${shownRule.name}」吗？已绑定该规则的角色将失去对应条件，操作不可撤回。`
          : '确定要删除该数据规则吗？删除后不可撤回。'
      }
      disabled={!rule}
      action={async () => {
        if (rule) await deleteDataRules([rule.id])
      }}
      invalidateKeys={[dataRuleKeys.all, roleKeys.all]}
      successMessage="删除数据规则成功"
    />
  )
}
