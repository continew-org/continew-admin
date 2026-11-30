import { useQueryClient } from '@tanstack/react-query'

import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { refreshMenus } from '@/hooks/use-menu'
import { deleteMenu, type MenuResp } from '@/lib/api/menu'

import { countDescendants } from './menu-tree'

interface MenuDeleteDialogProps {
  readonly menu: MenuResp | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onDeleted?: (menu: MenuResp) => void
}

function describeDescendants(navCount: number, buttonCount: number): string {
  const parts: string[] = []
  if (navCount > 0) parts.push(`${navCount} 个下级目录或菜单`)
  if (buttonCount > 0) parts.push(`${buttonCount} 个按钮权限`)
  return parts.join('和')
}

export function MenuDeleteDialog({ menu, open, onClose, onDeleted }: MenuDeleteDialogProps) {
  const queryClient = useQueryClient()
  const shownMenu = useLastRecord(menu)

  const { navCount, buttonCount } = shownMenu ? countDescendants(shownMenu) : { navCount: 0, buttonCount: 0 }
  const hasDescendants = navCount + buttonCount > 0

  const description = hasDescendants ? (
    <span className="block space-y-1">
      <span className="font-medium text-destructive">
        删除「{shownMenu?.title}」将同时删除其下 {describeDescendants(navCount, buttonCount)}。
      </span>
      <span className="block text-xs text-muted-foreground">已分配给角色的相关权限会一并失效，此操作不可撤回。</span>
    </span>
  ) : (
    `确定要删除菜单「${shownMenu?.title ?? ''}」吗？删除后配置将立即失效，此操作不可撤回。`
  )

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={hasDescendants ? '级联删除菜单' : '删除菜单'}
      description={description}
      confirmLabel={hasDescendants ? '确认级联删除' : '删除'}
      disabled={!menu}
      action={async () => {
        if (menu) {
          await deleteMenu(menu.id)
          void refreshMenus(queryClient)
          onDeleted?.(menu)
        }
      }}
      errorMessage="删除失败，请重试"
      successMessage={menu ? `菜单「${menu.title}」已删除` : null}
    />
  )
}
