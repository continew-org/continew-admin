import * as React from 'react'

import { useQuery } from '@tanstack/react-query'
import { type ColumnVisibilityState, type ExpandedState, useTable } from '@tanstack/react-table'

import { ChevronsDownUp, ChevronsUpDown, Plus, Search, X } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { InputGroup, InputGroupAddon, InputGroupInput } from '@/components/ui/input-group'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { usePermission } from '@/hooks/use-permission'
import { categoryKeys, getCategoryTree, type CategoryResp } from '@/lib/api/category'
import { dataTableFeatures } from '@/lib/data-table-features'

import { createCategoryColumns, type CategoryAction } from './category-columns'
import { CategoryDeleteDialog } from './category-delete-dialog'
import { CategoryFormDrawer } from './category-form-drawer'

const DEFAULT_COLUMN_VISIBILITY: ColumnVisibilityState = {
  createTime: false
}

const EMPTY_TREE: CategoryResp[] = []

/** Recursively filters tree nodes by name or description, preserving parent paths. */
function filterCategoryTree(nodes: CategoryResp[], keyword: string): CategoryResp[] {
  const q = keyword.toLowerCase().trim()
  if (!q) return nodes

  function filterNode(node: CategoryResp): CategoryResp | null {
    const matches = node.name.toLowerCase().includes(q) || Boolean(node.description?.toLowerCase().includes(q))
    const children = (node.children ?? []).flatMap(child => filterNode(child) ?? [])

    return matches || children.length > 0 ? { ...node, children } : null
  }

  return nodes.flatMap(node => filterNode(node) ?? [])
}

interface FormTarget {
  readonly categoryId: string | number | null
  readonly parentId: string | number | null
}

export function CategoryList() {
  const { hasPermission } = usePermission()

  const [searchInput, setSearchInput] = React.useState('')
  const keyword = searchInput.trim()

  // Root categories are expanded by default; deeper levels start collapsed.
  const [expanded, setExpanded] = React.useState<ExpandedState>({})
  const [columnVisibility, setColumnVisibility] = React.useState<ColumnVisibilityState>(DEFAULT_COLUMN_VISIBILITY)

  // One state per overlay: a null value means closed, so "which record" and "is it open" cannot drift apart.
  const [formTarget, setFormTarget] = React.useState<FormTarget | null>(null)
  const [deletingCategory, setDeletingCategory] = React.useState<CategoryResp | null>(null)

  const fullscreen = useFullscreenTransition()

  const query = useQuery({
    queryKey: categoryKeys.trees(),
    queryFn: ({ signal }) => getCategoryTree(undefined, signal)
  })

  const rawTree = query.data ?? EMPTY_TREE
  const filteredTree = React.useMemo(() => filterCategoryTree(rawTree, keyword), [rawTree, keyword])

  // Expand only the root categories by default once the tree arrives; deeper levels start collapsed.
  const rootsInitializedRef = React.useRef(false)
  React.useEffect(() => {
    if (rootsInitializedRef.current || !rawTree.length) {
      return
    }

    rootsInitializedRef.current = true
    setExpanded(Object.fromEntries(rawTree.map(node => [String(node.id), true])))
  }, [rawTree])

  React.useEffect(() => {
    if (keyword) {
      setExpanded(true)
    }
  }, [keyword])

  const handleRowAction = React.useCallback((action: CategoryAction, category: CategoryResp) => {
    if (action === 'edit') {
      setFormTarget({ categoryId: category.id, parentId: null })
      return
    }

    if (action === 'add-child') {
      setFormTarget({ categoryId: null, parentId: category.id })
      return
    }

    setDeletingCategory(category)
  }, [])

  const columns = React.useMemo(() => createCategoryColumns(handleRowAction), [handleRowAction])

  const table = useTable({
    features: dataTableFeatures,
    data: filteredTree,
    columns,
    getSubRows: (row: CategoryResp) => row.children,
    // Real IDs, so expanding or filtering keeps row identity and does not remount every row.
    getRowId: row => String(row.id),
    // The tree loads asynchronously; without this the post-load auto reset collapses the default
    // root-expanded state back to the empty default as soon as the data arrives.
    autoResetExpanded: false,
    state: {
      expanded,
      columnVisibility
    },
    manualPagination: true,
    paginateExpandedRows: false,
    onExpandedChange: setExpanded,
    onColumnVisibilityChange: setColumnVisibility
  })

  const isAllExpanded = table.getIsAllRowsExpanded()
  const handleToggleExpandAll = () => setExpanded(isAllExpanded ? {} : true)

  const filters = (
    <InputGroup className="w-full sm:w-64">
      <InputGroupAddon>
        <Search className="size-4" />
      </InputGroupAddon>
      <InputGroupInput
        className="text-sm"
        placeholder="搜索分类名称或描述"
        value={searchInput}
        onChange={event => setSearchInput(event.target.value)}
      />
      {searchInput ? (
        <InputGroupAddon align="inline-end">
          <Button type="button" variant="ghost" size="icon-xs" onClick={() => setSearchInput('')}>
            <X className="size-3.5" />
          </Button>
        </InputGroupAddon>
      ) : null}
    </InputGroup>
  )

  const actions = (
    <TableToolbar
      table={table}
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={() => setColumnVisibility(DEFAULT_COLUMN_VISIBILITY)}
      actions={
        <>
          {hasPermission('system:category:create') ? (
            <Button onClick={() => setFormTarget({ categoryId: null, parentId: null })}>
              <Plus />
              新增分类
            </Button>
          ) : null}

          <Button variant="outline" size="icon" onClick={handleToggleExpandAll}>
            {isAllExpanded ? <ChevronsDownUp /> : <ChevronsUpDown />}
          </Button>
        </>
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="分类管理"
        description="管理树形分类，支持层级展示与上下级维护"
        filters={filters}
        actions={actions}
        fullscreen={fullscreen}
      >
        <TableFillArea fullscreen={fullscreen}>
          <DataTable
            table={table}
            isLoading={query.isPending}
            isError={query.isError}
            isShowingPreviousRows={query.isPlaceholderData}
            onRetry={() => void query.refetch()}
            showPagination={false}
            fillHeight
          />
        </TableFillArea>
      </ListPageCard>

      <CategoryFormDrawer
        categoryId={formTarget?.categoryId ?? null}
        defaultParentId={formTarget?.parentId ?? null}
        open={formTarget !== null}
        categoryTree={rawTree}
        onClose={() => setFormTarget(null)}
      />
      <CategoryDeleteDialog
        category={deletingCategory}
        open={deletingCategory !== null}
        onClose={() => setDeletingCategory(null)}
      />
    </>
  )
}
