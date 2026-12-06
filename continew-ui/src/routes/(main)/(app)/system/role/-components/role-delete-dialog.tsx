import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteRoles, roleKeys, type RoleResp } from '@/lib/api/role'

interface RoleDeleteDialogProps {
  /** The role being deleted, or `null` before the first one is picked. */
  readonly role: RoleResp | null
  readonly open: boolean
  readonly onClose: () => void
  /** Lets the workbench hand the selection to a neighboring role. */
  readonly onDeleted?: (role: RoleResp) => void
}

export function RoleDeleteDialog({ role, open, onClose, onDeleted }: RoleDeleteDialogProps) {
  const { t } = useI18n()
  const shownRole = useLastRecord(role)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('role.delete')}
      description={shownRole ? t('role.confirmDelete', { name: shownRole.name }) : t('role.confirmDeleteUnknown')}
      disabled={!role}
      action={async () => {
        if (role) await deleteRoles([role.id])
      }}
      invalidateKeys={[roleKeys.all]}
      successMessage={t('role.deleted')}
      onSuccess={() => {
        if (role) onDeleted?.(role)
      }}
    />
  )
}
