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

import { RoleLinkageSwitch } from './role-linkage-switch'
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

const PERMISSION_TYPE_LABELS: Readonly<Record<number, string | undefined>> = {
  1: '目录',
  2: '菜单',
  3: '按钮'
}

const EMPTY_BASELINE: PermissionBaseline = { menuIds: [], menuCheckStrictly: false }

function toCheckablePermissionNodes(nodes: RolePermissionResp[]): CheckableTreeNode[] {
  return nodes.map(node => {
    const typeLabel = PERMISSION_TYPE_LABELS[Number(node.type)]

    return {
      id: String(node.id),
      parentId: node.parentId ? String(node.parentId) : null,
      label: node.title,
      searchTerms: node.permission ?? '',
      tag: typeLabel ? <Badge variant="secondary">{typeLabel}</Badge> : null,
      subtitle: node.permission ? <Badge variant="secondary">{node.permission}</Badge> : null,
      children: node.children?.length ? toCheckablePermissionNodes(node.children) : undefined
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
    if (discardVersion === 0) return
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

  const treeNodes = React.useMemo(() => toCheckablePermissionNodes(permTree.data ?? []), [permTree.data])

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
          aria-label={`${node.label} 按钮权限`}
          className="flex flex-col gap-1 pr-2 pb-2"
          style={{ paddingLeft: `calc(${context.depth + 1} * var(--tree-indent) + 0.375rem)` }}
        >
          <div className="flex items-center gap-2 pl-0.5 text-[11px] text-muted-foreground">
            <span className="tabular-nums">
              已选 {selectedCount}/{buttons.length}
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
                  全选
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
                  清空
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
    [buttonLayout, isSaving, readOnly]
  )

  const handleSave = async () => {
    if (!canSave) return

    setIsSaving(true)
    try {
      await updateRolePermission(role.id, {
        roleId: role.id,
        menuIds: selectedMenuIds,
        menuCheckStrictly
      })

      const next: PermissionBaseline = { menuIds: selectedMenuIds, menuCheckStrictly }
      setBaseline(next)
      toast.add({ title: '功能权限已保存', type: 'success' })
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
          searchPlaceholder="搜索菜单或权限名"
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
              ? '系统内置角色不可修改功能权限'
              : '当前账号无修改功能权限'
            : dirty
              ? '功能权限有未保存的修改'
              : '所有修改已保存'}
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
            放弃修改
          </Button>
          <Button type="button" size="sm" disabled={!canSave} onClick={() => void handleSave()}>
            {isSaving ? (
              <>
                <Spinner />
                保存中
              </>
            ) : (
              '保存'
            )}
          </Button>
        </div>
      </div>
    </div>
  )
}
