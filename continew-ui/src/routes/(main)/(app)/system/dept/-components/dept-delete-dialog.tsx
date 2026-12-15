import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteDept, deptKeys, type DeptResp } from '@/lib/api/dept'
import { roleKeys } from '@/lib/api/role'
import { userKeys } from '@/lib/api/user'

interface DeptDeleteDialogProps {
  readonly dept: DeptResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function DeptDeleteDialog({ dept, open, onClose }: DeptDeleteDialogProps) {
  const { t } = useI18n()
  const shownDept = useLastRecord(dept)

  const childCount = shownDept?.children?.length ?? 0
  const hasChildren = childCount > 0
  const isSystem = Boolean(shownDept?.isSystem)
  const cannotDelete = hasChildren || isSystem

  const description = isSystem ? (
    <span className="block space-y-1">
      <span className="font-medium text-destructive">
        {t('dept.builtInProtected', { name: shownDept?.name ?? '' })}
      </span>
      <span className="block text-xs text-muted-foreground">{t('dept.builtInHint')}</span>
    </span>
  ) : hasChildren ? (
    <span className="block space-y-1">
      <span className="font-medium text-destructive">
        {t('dept.hasChildren', { name: shownDept?.name ?? '', count: childCount })}
      </span>
      <span className="block text-xs text-muted-foreground">{t('dept.moveChildren')}</span>
    </span>
  ) : (
    t('dept.confirmDelete', { name: shownDept?.name ?? '' })
  )

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('dept.delete')}
      description={description}
      disabled={!dept}
      showConfirm={!cannotDelete}
      action={async () => {
        if (dept && !cannotDelete) await deleteDept(dept.id)
      }}
      invalidateKeys={[deptKeys.all, userKeys.deptTrees(), roleKeys.deptTrees()]}
      errorMessage={t('crud.deleteRetry')}
      successMessage={dept ? t('dept.deleted', { name: dept.name }) : null}
    />
  )
}
