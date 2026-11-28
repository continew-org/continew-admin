import { invalidateMenuRoutes } from '@/hooks/use-menu'
import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteMenu, menuKeys, type MenuResp } from '@/lib/api/menu'

interface MenuDeleteDialogProps {
  readonly menu: MenuResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function MenuDeleteDialog({ menu, open, onClose }: MenuDeleteDialogProps) {
  const { t } = useI18n()
  const shownMenu = useLastRecord(menu)

  const childCount = shownMenu?.children?.length ?? 0
  const hasChildren = childCount > 0

  const description = hasChildren ? (
    <span className="block space-y-1">
      <span className="font-medium text-destructive">
        {t('menu.hasChildren', { name: shownMenu?.title ?? '', count: childCount })}
      </span>
      <span className="block text-xs text-muted-foreground">{t('menu.moveChildren')}</span>
    </span>
  ) : (
    t('menu.confirmDelete', { name: shownMenu?.title ?? '' })
  )

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('menu.delete')}
      description={description}
      disabled={!menu}
      showConfirm={!hasChildren}
      action={async () => {
        if (menu && !hasChildren) await deleteMenu(menu.id)
      }}
      invalidateKeys={[menuKeys.all]}
      onSuccess={() => void invalidateMenuRoutes()}
      errorMessage={t('crud.deleteRetry')}
      successMessage={menu ? t('menu.deleted', { name: menu.title }) : null}
    />
  )
}
