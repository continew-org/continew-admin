import * as React from 'react'

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { cn } from 'cn'
import { Maximize2, Minimize2, Plus, RefreshCw, Trash2 } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { useAvailableHeight } from '@/hooks/use-available-height'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { refreshMenus } from '@/hooks/use-menu'
import { usePermission } from '@/hooks/use-permission'
import { listDataResources } from '@/lib/api/data-rule'
import { useI18n } from '@/lib/i18n'
import { clearMenuCache, getMenuTree, MENU_TYPE, menuKeys, type MenuResp, type MenuType } from '@/lib/api/menu'
import { reportError } from '@/lib/http'
import { dataRuleKeys } from '@/lib/query-keys'

import { MenuDeleteDialog } from './menu-delete-dialog'
import { MenuDetailWorkspace } from './menu-detail-workspace'
import { MenuFormDrawer } from './menu-form-drawer'
import {
  buildFilteredNavTree,
  collectFilteredNavIds,
  findAncestorIds,
  findMenuNodeById,
  type NavStatusFilter,
  pickFallbackMenuId,
  pickFirstFilteredMenuId,
  resolveCreateTarget
} from './menu-tree'
import { MenuTreePanel } from './menu-tree-panel'

const EMPTY_TREE: MenuResp[] = []

interface FormTarget {
  readonly menuId: string | number | null
  readonly parentId: string | number | null
  readonly defaultType: MenuType
  readonly lockType?: boolean
}

interface MenuListProps {
  /** The selected node id, kept in the URL by the route so a refresh or a shared link restores it. */
  readonly selectedId: string | null
  readonly onSelectedIdChange: (id: string | null) => void
}

export function MenuList({ selectedId, onSelectedIdChange }: MenuListProps) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const { hasPermission } = usePermission()

  const canCreate = hasPermission('system:menu:create')
  const canUpdate = hasPermission('system:menu:update')
  const canDelete = hasPermission('system:menu:delete')
  const canClearCache = hasPermission('system:menu:clearCache')
  const canReadDataRules = hasPermission('system:dataRule:list')

  const fullscreen = useFullscreenTransition()
  const workbenchRef = React.useRef<HTMLDivElement>(null)
  const remeasureWorkbench = useAvailableHeight(workbenchRef, '--menu-workbench-height')

  const [navKeyword, setNavKeyword] = React.useState('')
  const [navStatusFilter, setNavStatusFilter] = React.useState<NavStatusFilter>('all')
  const [expandedIds, setExpandedIds] = React.useState<Set<string>>(() => new Set())

  const [formTarget, setFormTarget] = React.useState<FormTarget | null>(null)
  const [deletingMenu, setDeletingMenu] = React.useState<MenuResp | null>(null)

  const query = useQuery({
    queryKey: menuKeys.trees(),
    queryFn: ({ signal }) => getMenuTree(undefined, signal)
  })

  const rawTree = query.data ?? EMPTY_TREE

  React.useLayoutEffect(() => {
    remeasureWorkbench()
  }, [remeasureWorkbench, query.isPending, rawTree.length])

  // A node restored from the URL may sit in a collapsed branch; open its ancestors once, when data first arrives.
  const restoredExpansionRef = React.useRef(false)
  React.useEffect(() => {
    if (restoredExpansionRef.current || rawTree.length === 0) return
    restoredExpansionRef.current = true
    if (selectedId === null) return
    const ancestors = findAncestorIds(rawTree, selectedId)
    if (ancestors.length > 0) setExpandedIds(new Set(ancestors))
  }, [rawTree, selectedId])

  const filteredNavTree = React.useMemo(
    () => buildFilteredNavTree(rawTree, navKeyword, navStatusFilter),
    [navKeyword, navStatusFilter, rawTree]
  )
  const isFiltering = navKeyword.trim() !== '' || navStatusFilter !== 'all'
  const visibleNavIds = React.useMemo(() => collectFilteredNavIds(filteredNavTree), [filteredNavTree])

  const effectiveSelectedId = React.useMemo(() => {
    if (filteredNavTree.length === 0) return null
    if (selectedId !== null && visibleNavIds.has(String(selectedId))) return selectedId
    // Unfiltered, only top-level rows are guaranteed visible in the collapsed tree, so default to the first of them.
    return isFiltering ? pickFirstFilteredMenuId(filteredNavTree) : filteredNavTree[0].node.id
  }, [filteredNavTree, isFiltering, selectedId, visibleNavIds])

  const selectedNode = React.useMemo(() => {
    if (effectiveSelectedId === null) return null
    return findMenuNodeById(rawTree, effectiveSelectedId)
  }, [effectiveSelectedId, rawTree])

  const dataResources = useQuery({
    queryKey: dataRuleKeys.resources(),
    queryFn: ({ signal }) => listDataResources(signal),
    enabled: canReadDataRules
  })

  // 数据资源声明了归属菜单时，规则配置跟随该菜单节点展示。
  const dataResource = React.useMemo(() => {
    if (!selectedNode) return null
    return (
      dataResources.data?.find(
        resource => resource.menuId !== null && Number(resource.menuId) === Number(selectedNode.id)
      ) ?? null
    )
  }, [dataResources.data, selectedNode])

  const clearCacheMutation = useMutation({
    mutationFn: () => clearMenuCache(),
    onSuccess: () => {
      toast.add({ title: t('menu.cacheCleared'), type: 'success' })
      void refreshMenus(queryClient)
    },
    onError: error => reportError(error, t('menu.cacheClearFailed'))
  })

  const handleToggleExpand = React.useCallback((id: string) => {
    setExpandedIds(prev => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }, [])

  const handleToggleExpandAll = React.useCallback((allDirIds: string[]) => {
    setExpandedIds(prev => {
      const allExpanded = allDirIds.length > 0 && allDirIds.every(id => prev.has(id))
      return allExpanded ? new Set() : new Set(allDirIds)
    })
  }, [])

  const handleSelectNode = React.useCallback(
    (id: string | number) => {
      onSelectedIdChange(String(id))
      const ancestors = findAncestorIds(rawTree, id)
      if (ancestors.length > 0) {
        setExpandedIds(prev => {
          const next = new Set(prev)
          let changed = false
          for (const ancestorId of ancestors) {
            if (!next.has(ancestorId)) {
              next.add(ancestorId)
              changed = true
            }
          }
          return changed ? next : prev
        })
      }
    },
    [onSelectedIdChange, rawTree]
  )

  const handleResetFilters = React.useCallback(() => {
    setNavKeyword('')
    setNavStatusFilter('all')
  }, [])

  const handleCreate = () => {
    setFormTarget({ menuId: null, ...resolveCreateTarget(selectedNode) })
  }

  const handleCreateChildMenu = React.useCallback((parent: MenuResp) => {
    setFormTarget({ menuId: null, parentId: parent.id, defaultType: MENU_TYPE.MENU })
  }, [])

  const handleCreateButton = React.useCallback((parent: MenuResp) => {
    setFormTarget({ menuId: null, parentId: parent.id, defaultType: MENU_TYPE.BUTTON, lockType: true })
  }, [])

  const handleEdit = React.useCallback((node: MenuResp) => {
    setFormTarget({ menuId: node.id, parentId: node.parentId ?? null, defaultType: node.type })
  }, [])

  const handleDelete = React.useCallback(
    (node: MenuResp) => {
      // Filtering can hide children; the cascade warning must count the stored subtree.
      setDeletingMenu(findMenuNodeById(rawTree, node.id) ?? node)
    },
    [rawTree]
  )

  const handleDeleted = React.useCallback(
    (deleted: MenuResp) => {
      // The selection also needs the fallback when it sat anywhere inside the deleted subtree.
      const ids = new Set<string>()
      const collect = (node: MenuResp) => {
        ids.add(String(node.id))
        node.children?.forEach(collect)
      }
      collect(deleted)

      if (selectedId !== null && ids.has(String(selectedId))) {
        const fallbackId = pickFallbackMenuId(rawTree, deleted.id)
        onSelectedIdChange(fallbackId === null ? null : String(fallbackId))
      }
    },
    [onSelectedIdChange, rawTree, selectedId]
  )

  return (
    <>
      {fullscreen.isFullscreen && <div ref={fullscreen.spacerRef} style={{ height: fullscreen.reservedHeight }} />}

      <div
        ref={fullscreen.fullscreenRef}
        className={cn(
          'flex min-h-0 flex-1 flex-col gap-4',
          fullscreen.isFullscreen && 'h-screen bg-background p-4 md:p-6'
        )}
      >
        {/* 页面顶栏：主标题与全局操作 */}
        <div className="flex shrink-0 flex-wrap items-center justify-between gap-3">
          <h1 className="font-heading text-xl font-semibold tracking-tight">{t('menu.page')}</h1>

          <div className="flex items-center gap-2">
            {canCreate && (
              <Button type="button" size="sm" onClick={handleCreate}>
                <Plus />
                {t('menu.create')}
              </Button>
            )}

            <Button
              type="button"
              variant="outline"
              size="icon-sm"
              aria-label={t('menu.refreshTree')}
              title={t('tabs.refresh')}
              disabled={query.isFetching && !query.isPending}
              onClick={() => void query.refetch()}
            >
              <RefreshCw className={cn(query.isFetching && !query.isPending && 'animate-spin')} />
            </Button>

            {canClearCache && (
              <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={clearCacheMutation.isPending}
                onClick={() => clearCacheMutation.mutate()}
              >
                {clearCacheMutation.isPending ? <Spinner /> : <Trash2 />}
                {t('crud.clearCache')}
              </Button>
            )}

            <Button
              type="button"
              variant="outline"
              size="icon-sm"
              aria-label={fullscreen.isFullscreen ? t('shell.exitFullscreen') : t('shell.fullscreen')}
              title={fullscreen.isFullscreen ? t('shell.exitFullscreen') : t('shell.fullscreen')}
              onClick={fullscreen.toggleFullscreen}
            >
              {fullscreen.isFullscreen ? <Minimize2 /> : <Maximize2 />}
            </Button>
          </div>
        </div>

        {/* 左右分栏工作台：< 1024px 上下堆叠，>= 1024px 贴合视口剩余高度双栏独立滚动 */}
        <div
          ref={workbenchRef}
          className={cn(
            'grid min-h-0 flex-1 grid-cols-1 gap-4 lg:grid-cols-[296px_minmax(0,1fr)] xl:grid-cols-[320px_minmax(0,1fr)]',
            !fullscreen.isFullscreen && 'lg:h-(--menu-workbench-height) lg:max-h-(--menu-workbench-height) lg:flex-none'
          )}
        >
          <MenuTreePanel
            filteredTree={filteredNavTree}
            hasRawData={rawTree.length > 0}
            keyword={navKeyword}
            onKeywordChange={setNavKeyword}
            statusFilter={navStatusFilter}
            onStatusFilterChange={setNavStatusFilter}
            isLoading={query.isPending}
            isError={query.isError}
            onRetry={() => void query.refetch()}
            selectedId={selectedNode?.id ?? null}
            expandedIds={expandedIds}
            onToggleExpand={handleToggleExpand}
            onToggleExpandAll={handleToggleExpandAll}
            onSelect={handleSelectNode}
            canCreate={canCreate}
            canUpdate={canUpdate}
            canDelete={canDelete}
            onCreateChildMenu={handleCreateChildMenu}
            onCreateButton={handleCreateButton}
            onEdit={handleEdit}
            onDelete={handleDelete}
          />

          <MenuDetailWorkspace
            node={selectedNode}
            dataResource={dataResource}
            emptyTitle={rawTree.length > 0 && isFiltering ? t('menu.noFilteredMenus') : undefined}
            isLoading={query.isPending}
            keyword={navKeyword}
            statusFilter={navStatusFilter}
            onResetFilters={handleResetFilters}
            canCreate={canCreate}
            canUpdate={canUpdate}
            canDelete={canDelete}
            onSelectNode={handleSelectNode}
            onEdit={handleEdit}
            onDelete={handleDelete}
            onCreateChildMenu={handleCreateChildMenu}
            onCreateButton={handleCreateButton}
          />
        </div>
      </div>

      <MenuFormDrawer
        menuId={formTarget?.menuId ?? null}
        defaultParentId={formTarget?.parentId ?? null}
        defaultType={formTarget?.defaultType}
        lockType={formTarget?.lockType}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
        menuTree={rawTree}
      />

      <MenuDeleteDialog
        menu={deletingMenu}
        open={deletingMenu !== null}
        onClose={() => setDeletingMenu(null)}
        onDeleted={handleDeleted}
      />
    </>
  )
}
