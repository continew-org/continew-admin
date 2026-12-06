import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteStorages, type StorageResp } from '@/lib/api/storage'
import { storageKeys } from '@/lib/query-keys'

interface StorageDeleteDialogProps {
  /** The storage being deleted, or `null` before the first one is picked. */
  readonly storage: StorageResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/**
 * Confirms deleting one storage. The backend refuses to delete a storage that still has files
 * associated with it, or that is the default one, and reports why.
 */
export function StorageDeleteDialog({ storage, open, onClose }: StorageDeleteDialogProps) {
  const { t } = useI18n()
  // Keep the storage named after the dialog starts closing and `storage` is already null.
  const shownStorage = useLastRecord(storage)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('storage.delete')}
      description={
        shownStorage === null
          ? t('storage.confirmDelete')
          : t('storage.deleteNamed', { name: shownStorage.name, code: shownStorage.code })
      }
      disabled={!storage}
      action={async () => {
        if (storage) await deleteStorages([storage.id])
      }}
      invalidateKeys={[storageKeys.all]}
    />
  )
}
