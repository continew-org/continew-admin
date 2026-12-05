import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteDict, deleteDictItem, dictKeys, type DictItemResp, type DictResp } from '@/lib/api/dict'

export type DictDeleteTarget = { type: 'dict'; dict: DictResp } | { type: 'item'; item: DictItemResp }

interface DictDeleteDialogProps {
  readonly target: DictDeleteTarget | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Confirms deleting a dictionary (with its items) or one dictionary item. */
export function DictDeleteDialog({ target, open, onClose }: DictDeleteDialogProps) {
  const { t } = useI18n()
  // Keep the last target during the close animation, where `target` is already null.
  const shownTarget = useLastRecord(target)

  const description =
    shownTarget === null
      ? t('crud.confirmDelete')
      : shownTarget.type === 'dict'
        ? t('dict.confirmDelete', { name: shownTarget.dict.name })
        : t('dict.confirmDeleteItem', { name: shownTarget.item.label })

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={shownTarget?.type === 'dict' ? t('dict.delete') : t('dict.deleteItem')}
      description={description}
      disabled={!target}
      action={async () => {
        if (!target) return
        if (target.type === 'dict') {
          await deleteDict(target.dict.id)
        } else {
          await deleteDictItem(target.item.id)
        }
      }}
      // Deleting a dictionary only changes the dictionary list; its item page disappears with the
      // panel, so refetching `dictKeys.items()` there would hit a just-deleted dictionary for nothing.
      invalidateKeys={
        target?.type === 'item' ? [dictKeys.items(), dictKeys.displays()] : [dictKeys.lists(), dictKeys.displays()]
      }
    />
  )
}
