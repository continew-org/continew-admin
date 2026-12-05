import { useQueryClient } from '@tanstack/react-query'

import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { refreshMenus } from '@/hooks/use-menu'
import { deleteMenu, type MenuResp } from '@/lib/api/menu'
import { useI18n } from '@/lib/i18n'
import { menuDisplayTitle } from '@/lib/translated-name'

import { countDescendants } from './menu-tree'

interface MenuDeleteDialogProps {
  readonly menu: MenuResp | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onDeleted?: (menu: MenuResp) => void
}

export function MenuDeleteDialog({ menu, open, onClose, onDeleted }: MenuDeleteDialogProps) {
  const { t, locale } = useI18n()
  const queryClient = useQueryClient()
  const shownMenu = useLastRecord(menu)

  const { navCount, buttonCount } = shownMenu ? countDescendants(shownMenu) : { navCount: 0, buttonCount: 0 }
  const hasDescendants = navCount + buttonCount > 0
  const describeDescendants = () => {
    const parts: string[] = []
    if (navCount > 0) parts.push(t('menu.descendantNav', { count: navCount }))
    if (buttonCount > 0) parts.push(t('menu.descendantButtons', { count: buttonCount }))
    return parts.join(t('menu.descendantJoin'))
  }

  const description = hasDescendants ? (
    <span className="block space-y-1">
      <span className="font-medium text-destructive">
        {t('menu.deleteCascadeIntro', {
          name: shownMenu ? menuDisplayTitle(shownMenu, locale) : '',
          descendants: describeDescendants()
        })}
      </span>
      <span className="block text-xs text-muted-foreground">{t('menu.deleteCascadeNote')}</span>
    </span>
  ) : (
    t('menu.confirmDelete', { name: shownMenu ? menuDisplayTitle(shownMenu, locale) : '' })
  )

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={hasDescendants ? t('menu.deleteCascade') : t('menu.delete')}
      description={description}
      confirmLabel={hasDescendants ? t('menu.confirmCascadeDelete') : t('crud.delete')}
      disabled={!menu}
      action={async () => {
        if (menu) {
          await deleteMenu(menu.id)
          void refreshMenus(queryClient)
          onDeleted?.(menu)
        }
      }}
      errorMessage={t('crud.deleteRetry')}
      successMessage={menu ? t('menu.deleted', { name: menuDisplayTitle(menu, locale) }) : null}
    />
  )
}
