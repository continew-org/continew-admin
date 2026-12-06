import * as React from 'react'

import { useQuery, useQueryClient } from '@tanstack/react-query'

import { KeyRound } from 'lucide-react'

import { type CheckableTreeNode, CheckableTree } from '@/components/checkable-tree'
import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldLabel } from '@/components/ui/field'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/components/ui/toast'
import { buildTreeIndex } from '@/components/ui/tree'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import { useLastRecord } from '@/hooks/use-last-record'
import { MENU_TYPE_KEYS, type MenuType } from '@/lib/api/menu'
import { useI18n } from '@/lib/i18n'
import { t as translateNow, type Translator } from '@/lib/i18n/messages'
import {
  listRolePermissionTree,
  roleKeys,
  type RolePermissionResp,
  type RoleResp,
  updateRolePermission
} from '@/lib/api/role'
import { withAncestorKeys } from '@/lib/tree-check'

import { useRoleDetail } from './use-role-detail'

interface RolePermissionDrawerProps {
  readonly role: RoleResp | null
  readonly open: boolean
  readonly onClose: () => void
}

function toCheckablePermissionNodes(nodes: RolePermissionResp[], t: Translator): CheckableTreeNode[] {
  return nodes.map(node => {
    const typeLabel = MENU_TYPE_KEYS[Number(node.type) as MenuType]

    return {
      id: String(node.id),
      parentId: node.parentId ? String(node.parentId) : null,
      label: node.title,
      searchTerms: node.permission ?? '',
      tag: typeLabel ? <Badge variant="secondary">{t(typeLabel)}</Badge> : null,
      subtitle: node.permission ? <Badge variant="secondary">{node.permission}</Badge> : null,
      children: node.children?.length ? toCheckablePermissionNodes(node.children, t) : undefined
    }
  })
}

export function RolePermissionDrawer({ role, open, onClose }: RolePermissionDrawerProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const shownRole = useLastRecord(role)
  const roleId = shownRole?.id ?? null

  const detail = useRoleDetail(roleId, { enabled: open })

  const permTree = useQuery({
    queryKey: roleKeys.permissions(),
    queryFn: ({ signal }) => listRolePermissionTree(signal),
    enabled: open
  })

  const [selectedMenuIds, setSelectedMenuIds] = React.useState<Array<string | number>>([])
  const [menuCheckStrictly, setMenuCheckStrictly] = React.useState(false)
  const [isSubmitting, setIsSubmitting] = React.useState(false)

  useFillFormOnce({
    open,
    isEdit: true,
    entityKey: roleId,
    record: detail.data,
    version: detail.dataUpdatedAt,
    buildValues: ({ record }) =>
      record
        ? { menuIds: record.menuIds.map(String), menuCheckStrictly: record.menuCheckStrictly }
        : { menuIds: [] as string[], menuCheckStrictly: false },
    apply: values => {
      setSelectedMenuIds(values.menuIds)
      setMenuCheckStrictly(values.menuCheckStrictly)
    },
    resetOnClose: false
  })

  const treeNodes = React.useMemo(() => toCheckablePermissionNodes(permTree.data ?? [], t), [permTree.data, t])
  const treeIndex = React.useMemo(() => buildTreeIndex(treeNodes), [treeNodes])

  // The switch is on in cascade mode; a half-checked branch still needs its parent menus, or the
  // granted leaves never reach the route tree.
  const menuIdsToSubmit = React.useMemo(
    () => (menuCheckStrictly ? selectedMenuIds : withAncestorKeys(treeIndex, selectedMenuIds.map(String))),
    [menuCheckStrictly, selectedMenuIds, treeIndex]
  )

  const handleSave = async () => {
    if (roleId === null) return

    setIsSubmitting(true)
    try {
      await updateRolePermission(roleId, {
        roleId,
        menuIds: menuIdsToSubmit,
        menuCheckStrictly
      })

      toast.add({ title: translateNow('role.permissionsUpdated'), type: 'success' })
      onClose()
      void queryClient.invalidateQueries({ queryKey: roleKeys.all })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsSubmitting(false)
    }
  }

  const isLoading = detail.isPending || detail.fetchStatus !== 'idle' || permTree.isPending
  const isLoadError = !isLoading && (detail.isError || permTree.isError)

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t('role.assignPermissions')}
      icon={<KeyRound className="size-4" />}
      badge={shownRole ? <Badge variant="secondary">{shownRole.name}</Badge> : undefined}
      width={36}
      closeDisabled={isSubmitting}
    >
      {isLoading ? (
        <div className="flex flex-col gap-4 p-4">
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-64 w-full" />
        </div>
      ) : isLoadError ? (
        <QueryState
          state="error"
          className="p-6"
          onRetry={() => {
            void detail.refetch()
            void permTree.refetch()
          }}
        />
      ) : (
        <div className="flex min-h-0 flex-1 flex-col">
          <div className="flex min-h-0 flex-1 flex-col gap-3 p-4">
            <Field orientation="horizontal">
              <FieldContent>
                <FieldLabel>{t('role.cascade')}</FieldLabel>
                <FieldDescription>
                  {menuCheckStrictly ? t('role.independentMenus') : t('role.menuCascadeHint')}
                </FieldDescription>
              </FieldContent>
              <Switch checked={!menuCheckStrictly} onCheckedChange={checked => setMenuCheckStrictly(!checked)} />
            </Field>

            <CheckableTree
              data={treeNodes}
              checkedKeys={selectedMenuIds}
              onCheckedChange={setSelectedMenuIds}
              checkStrictly={menuCheckStrictly}
              searchPlaceholder={t('role.searchPermissions')}
              fillHeight
            />
          </div>

          <DrawerFooter>
            <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
              {t('crud.cancel')}
            </Button>
            <Button type="button" disabled={isSubmitting} onClick={handleSave}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  {t('crud.saving')}
                </>
              ) : (
                t('crud.save')
              )}
            </Button>
          </DrawerFooter>
        </div>
      )}
    </EntityDrawer>
  )
}
