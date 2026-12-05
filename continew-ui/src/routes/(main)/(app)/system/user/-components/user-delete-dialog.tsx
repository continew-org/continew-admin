import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteUser, userKeys, type UserResp } from '@/lib/api/user'

import { userLabel } from './user-display'

interface UserDeleteDialogProps {
  /** The user being deleted, or `null` before the first one is picked. */
  readonly user: UserResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function UserDeleteDialog({ user, open, onClose }: UserDeleteDialogProps) {
  const { t } = useI18n()
  const shownUser = useLastRecord(user)
  const shownLabel = userLabel(shownUser)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('user.delete')}
      description={shownUser ? t('user.confirmDelete', { name: shownLabel }) : t('user.confirmDeleteUnknown')}
      disabled={!user}
      action={async () => {
        if (user) await deleteUser(user.id)
      }}
      invalidateKeys={[userKeys.all]}
    />
  )
}
