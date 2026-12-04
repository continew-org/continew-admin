import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { categoryKeys, deleteCategory, type CategoryResp } from '@/lib/api/category'

interface CategoryDeleteDialogProps {
  /** The category being deleted, or `null` before the first one is picked. */
  readonly category: CategoryResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function CategoryDeleteDialog({ category, open, onClose }: CategoryDeleteDialogProps) {
  const shownCategory = useLastRecord(category)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除分类"
      description={
        shownCategory
          ? `是否确定删除分类「${shownCategory.name}」？存在下级分类时不允许删除，删除后不可恢复`
          : '是否确定删除该分类？存在下级分类时不允许删除，删除后不可恢复'
      }
      disabled={!category}
      action={async () => {
        if (category) await deleteCategory(category.id)
      }}
      invalidateKeys={[categoryKeys.all]}
    />
  )
}
