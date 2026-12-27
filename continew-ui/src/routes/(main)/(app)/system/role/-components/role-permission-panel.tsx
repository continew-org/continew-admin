import * as React from 'react'

import { useQuery, useQueryClient } from '@tanstack/react-query'

import { RotateCcw } from 'lucide-react'

import { cn } from 'cn'

import { type CheckableTreeNode, CheckableTree } from '@/components/checkable-tree'
import { QueryState } from '@/components/query-state'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import type { TreeNodeExtraContext } from '@/components/ui/tree'
import {
  listRolePermissionTree,
  roleKeys,
  type RolePermissionResp,
  type RoleResp,
  updateRolePermission
} from '@/lib/api/role'
import { useI18n } from '@/lib/i18n'
import type { LabelKey, Translator } from '@/lib/i18n/messages'

import { RoleLinkageSwitch } from './role-linkage-switch'
import { resolveRolePermissionMenuIds } from './role-workbench'
import { useRoleDetail } from './use-role-detail'

interface RolePermissionPanelProps {
  readonly role: RoleResp
  readonly discardVersion: number
  readonly canUpdate: boolean
  readonly onDirtyChange: (dirty: boolean) => void
}

interface PermissionBaseline {
  readonly menuIds: string[]
  readonly menuCheckStrictly: boolean
}

const PERMISSION_TYPE_KEYS: Readonly<Record<number, LabelKey | undefined>> = {
  1: 'menu.type.directory',
  2: 'menu.type.menu',
  3: 'menu.type.button'
}

const EMPTY_BASELINE: PermissionBaseline = { menuIds: [], menuCheckStrictly: false }

function toCheckablePermissionNodes(nodes: RolePermissionResp[], t: Translator): CheckableTreeNode[] {
  return nodes.map(node => {
    const typeKey = PERMISSION_TYPE_KEYS[Number(node.type)]

    return {
      id: String(node.id),
      parentId: node.parentId ? String(node.parentId) : null,
      label: node.title,
      searchTerms: node.permission ?? '',
      tag: typeKey ? <Badge variant="secondary">{t(typeKey)}</Badge> : null,
      subtitle: node.permission ? <Badge variant="secondary">{node.permission}</Badge> : null,
      children: node.children?.length ? toCheckablePermissionNodes(node.children, t) : undefined
    }
  })
}

function permissionSignature(menuIds: readonly (string | number)[], menuCheckStrictly: boolean): string {
  return `${[...menuIds].map(String).sort().join(',')}|${menuCheckStrictly ? 1 : 0}`
}

interface PermissionButton {
  readonly id: string
  readonly title: string
  readonly permission?: string | null
}

interface ButtonLayout {
  readonly byParent: Map<string, PermissionButton[]>
  readonly hidden: Set<string>
}

function collectButtonLayout(nodes: RolePermissionResp[], layout: ButtonLayout) {
  for (const node of nodes) {
    const buttons: PermissionButton[] = []
    for (const child of node.children ?? []) {
      if (Number(child.type) === 3) {
        buttons.push({ id: String(child.id), title: child.title, permission: child.permission })
        layout.hidden.add(String(child.id))
      }
    }
    if (buttons.length > 0) {
      layout.byParent.set(String(node.id), buttons)
    }
    if (node.children?.length) {
      collectButtonLayout(node.children, layout)
    }
  }
}

export function RolePermissionPanel({ role, discardVersion, canUpdate, onDirtyChange }: RolePermissionPanelProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()

  const detail = useRoleDetail(role.id)
  const permTree = useQuery({
    queryKey: roleKeys.permissions(),
    queryFn: ({ signal }) => listRolePermissionTree(signal)
  })

  const [selectedMenuIds, setSelectedMenuIds] = React.useState<string[]>([])
  const [menuCheckStrictly, setMenuCheckStrictly] = React.useState(false)
  const [baseline, setBaseline] = React.useState<PermissionBaseline>(EMPTY_BASELINE)
  const [isSaving, setIsSaving] = React.useState(false)

  const seededRoleRef = React.useRef<string | null>(null)
  const baselineRef = React.useRef(baseline)
  baselineRef.current = baseline
  // 角色切换会带着累计的放弃版本重新挂载，只响应挂载之后的新版本，避免初始空基线覆盖已播种的数据
  const mountDiscardVersionRef = React.useRef(discardVersion)

  React.useEffect(() => {
    if (!detail.data) return
    const roleId = String(role.id)
    if (seededRoleRef.current === roleId) return

    seededRoleRef.current = roleId
    const next: PermissionBaseline = {
      menuIds: (detail.data.menuIds ?? []).map(String),
      menuCheckStrictly: Boolean(detail.data.menuCheckStrictly)
    }
    setSelectedMenuIds(next.menuIds)
    setMenuCheckStrictly(next.menuCheckStrictly)
    setBaseline(next)
  }, [detail.data, role.id])

  React.useEffect(() => {
    if (discardVersion === mountDiscardVersionRef.current) return
    setSelectedMenuIds(baselineRef.current.menuIds)
    setMenuCheckStrictly(baselineRef.current.menuCheckStrictly)
  }, [discardVersion])

  const dirty = React.useMemo(
    () =>
      permissionSignature(selectedMenuIds, menuCheckStrictly) !==
      permissionSignature(baseline.menuIds, baseline.menuCheckStrictly),
    [baseline, menuCheckStrictly, selectedMenuIds]
  )

  React.useEffect(() => {
    onDirtyChange(dirty)
  }, [dirty, onDirtyChange])

  const treeNodes = React.useMemo(() => toCheckablePermissionNodes(permTree.data ?? [], t), [permTree.data, t])

  const buttonLayout = React.useMemo(() => {
    const layout: ButtonLayout = { byParent: new Map(), hidden: new Set() }
    collectButtonLayout(permTree.data ?? [], layout)
    return layout
  }, [permTree.data])

  const readOnly = Boolean(role.isSystem) || !canUpdate
  const canSave = !readOnly && dirty && !isSaving

  const isHiddenNode = React.useCallback((node: CheckableTreeNode) => buttonLayout.hidden.has(node.id), [buttonLayout])

  const renderButtonGroup = React.useCallback(
    (node: CheckableTreeNode, context: TreeNodeExtraContext) => {
      const buttons = buttonLayout.byParent.get(node.id)
      if (!buttons?.length || !context.expanded) return null

      const selectedCount = buttons.filter(button => context.checkedKeys.has(button.id)).length
      const interactive = !readOnly && !isSaving

      return (
        <div
          role="group"
          aria-label={t('role.buttonGroupAria', { name: node.label })}
          className="flex flex-col gap-1 pr-2 pb-2"
          style={{ paddingLeft: `calc(${context.depth + 1} * var(--tree-indent) + 0.375rem)` }}
        >
          <div className="flex items-center gap-2 pl-0.5 text-[11px] text-muted-foreground">
            <span className="tabular-nums">
              {t('role.selectedButtons', { selected: selectedCount, total: buttons.length })}
            </span>
            {interactive && (
              <div className="ml-auto flex items-center gap-2">
                <button
                  type="button"
                  disabled={selectedCount === buttons.length}
                  onClick={() =>
                    context.setNodesChecked(
                      buttons.map(button => button.id),
                      true
                    )
                  }
                  className="rounded px-1 py-0.5 hover:bg-accent hover:text-foreground disabled:pointer-events-none disabled:opacity-40"
                >
                  {t('crud.selectAll')}
                </button>
                <button
                  type="button"
                  disabled={selectedCount === 0}
                  onClick={() =>
                    context.setNodesChecked(
                      buttons.map(button => button.id),
                      false
                    )
                  }
                  className="rounded px-1 py-0.5 hover:bg-accent hover:text-foreground disabled:pointer-events-none disabled:opacity-40"
                >
                  {t('crud.clear')}
                </button>
              </div>
            )}
          </div>

          <div className="grid w-full grid-cols-2 gap-1 sm:grid-cols-3 xl:grid-cols-4">
            {buttons.map(button => {
              const checked = context.checkedKeys.has(button.id)
              const disabled = readOnly || isSaving || context.disabledKeys.has(button.id)

              return (
                <button
                  key={button.id}
                  type="button"
                  disabled={disabled}
                  aria-pressed={checked}
                  title={button.permission ?? undefined}
                  onClick={() => context.toggle(button.id)}
                  className={cn(
                    'flex min-w-0 items-center gap-1.5 rounded-md border px-1.5 py-1 text-left text-xs transition-colors',
                    checked
                      ? 'border-primary/35 bg-primary/10 font-medium text-foreground'
                      : 'border-transparent text-muted-foreground',
                    disabled
                      ? 'cursor-not-allowed opacity-50'
                      : 'cursor-pointer hover:bg-accent/60 hover:text-foreground'
                  )}
                >
                  <Checkbox
                    checked={checked}
                    disabled={disabled}
                    tabIndex={-1}
                    aria-hidden
                    className="pointer-events-none"
                  />
                  <span className="truncate">{button.title}</span>
                </button>
              )
            })}
          </div>
        </div>
      )
    },
    [buttonLayout, isSaving, readOnly, t]
  )

  const handleSave = async () => {
    if (!canSave) return

    const submittedMenuIds = resolveRolePermissionMenuIds(permTree.data ?? [], selectedMenuIds, menuCheckStrictly)
    const submittedCheckStrictly = menuCheckStrictly
    setIsSaving(true)
    try {
      await updateRolePermission(role.id, {
        roleId: role.id,
        menuIds: submittedMenuIds,
        menuCheckStrictly: submittedCheckStrictly
      })

      const next: PermissionBaseline = { menuIds: submittedMenuIds, menuCheckStrictly: submittedCheckStrictly }
      baselineRef.current = next
      setSelectedMenuIds(next.menuIds)
      setMenuCheckStrictly(next.menuCheckStrictly)
      setBaseline(next)
      toast.add({ title: t('role.permissionSavedToast'), type: 'success' })
      void queryClient.invalidateQueries({ queryKey: roleKeys.all })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsSaving(false)
    }
  }

  const isLoading = detail.isPending || detail.fetchStatus !== 'idle' || permTree.isPending
  const isLoadError = !isLoading && (detail.isError || permTree.isError)

  if (isLoading) {
    return (
      <div className="flex flex-col gap-4 p-4 md:p-5">
        <Skeleton className="h-14 w-full rounded-lg" />
        <Skeleton className="h-72 w-full rounded-lg" />
      </div>
    )
  }

  if (isLoadError) {
    return (
      <QueryState
        state="error"
        className="p-6"
        onRetry={() => {
          void detail.refetch()
          void permTree.refetch()
        }}
      />
    )
  }

  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="flex min-h-0 flex-1 flex-col p-4 md:p-5">
        <CheckableTree
          data={treeNodes}
          checkedKeys={selectedMenuIds}
          onCheckedChange={keys => setSelectedMenuIds(keys.map(String))}
          checkStrictly={menuCheckStrictly}
          searchPlaceholder={t('role.searchPermissions')}
          showSelectActions={!readOnly}
          readOnly={readOnly || isSaving}
          shouldHideNode={isHiddenNode}
          renderNodeExtra={renderButtonGroup}
          toolbarExtra={
            <RoleLinkageSwitch
              checked={!menuCheckStrictly}
              disabled={readOnly || isSaving}
              onCheckedChange={checked => setMenuCheckStrictly(!checked)}
            />
          }
          fillHeight
        />
      </div>

      <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-t bg-muted/20 px-4 py-3">
        <span className={cn('text-xs', dirty && !readOnly ? 'text-foreground' : 'text-muted-foreground')}>
          {readOnly
            ? role.isSystem
              ? t('role.readOnlyPermissionBuiltIn')
              : t('role.readOnlyPermission')
            : dirty
              ? t('role.permissionDirty')
              : t('role.allSaved')}
        </span>

        <div className="flex items-center gap-2">
          <Button
            type="button"
            variant="outline"
            size="sm"
            disabled={readOnly || !dirty || isSaving}
            onClick={() => {
              setSelectedMenuIds(baseline.menuIds)
              setMenuCheckStrictly(baseline.menuCheckStrictly)
            }}
          >
            <RotateCcw />
            {t('role.discardChanges')}
          </Button>
          <Button type="button" size="sm" disabled={!canSave} onClick={() => void handleSave()}>
            {isSaving ? (
              <>
                <Spinner />
                {t('crud.saving')}
              </>
            ) : (
              t('crud.save')
            )}
          </Button>
        </div>
      </div>
    </div>
  )
}
