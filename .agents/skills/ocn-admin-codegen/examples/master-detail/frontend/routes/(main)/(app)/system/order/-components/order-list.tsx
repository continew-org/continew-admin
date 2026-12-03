import * as React from 'react'

import { type PaginationState } from '@tanstack/react-table'

import { Plus, RefreshCw } from 'lucide-react'

import { DataTable } from '@/components/data-table'
import { ListPageCard } from '@/components/list-page-card'
import { TableFillArea } from '@/components/table-fill-area'
import { TableSearch } from '@/components/table-search'
import { TableToolbar } from '@/components/table-toolbar'
import { Button } from '@/components/ui/button'
import { useFullscreenTransition } from '@/hooks/use-fullscreen-transition'
import { useListTable } from '@/hooks/use-list-table'
import { usePermission } from '@/hooks/use-permission'
import { listOrders, orderKeys, type OrderResp } from '@/lib/api/order'
import type { PageResp } from '@/lib/api/types'

import { createOrderColumns, type OrderAction } from './order-columns'
import { OrderDeleteDialog } from './order-delete-dialog'
import { OrderDetailDrawer } from './order-detail-drawer'
import { OrderFormDrawer } from './order-form-drawer'

const DEFAULT_SORT = 'id,desc'

const SKELETON_WIDTHS = ['mx-auto w-6', 'w-36', 'w-24', 'w-32', 'w-20', 'w-16', 'w-28', 'mx-auto w-10']

export function OrderList() {
  const { hasPermission } = usePermission()

  const [searchInput, setSearchInput] = React.useState('')
  const [keyword, setKeyword] = React.useState('')

  // One state per overlay: a null value means it is closed, so "which record" and "is it open" can
  // never drift apart. The form drawer holds an object, because a null id there means 新增.
  const [formTarget, setFormTarget] = React.useState<{ orderId: string | number | null } | null>(null)
  const [detailOrderId, setDetailOrderId] = React.useState<string | number | null>(null)
  const [deletingOrder, setDeletingOrder] = React.useState<OrderResp | null>(null)
  const fullscreen = useFullscreenTransition()

  const handleRowAction = React.useCallback((action: OrderAction, order: OrderResp) => {
    if (action === 'detail') {
      setDetailOrderId(order.id)
      return
    }

    if (action === 'edit') {
      setFormTarget({ orderId: order.id })
      return
    }

    setDeletingOrder(order)
  }, [])

  const buildQuery = React.useCallback(
    (pagination: PaginationState) => {
      const params = {
        page: pagination.pageIndex + 1,
        size: pagination.pageSize,
        keyword: keyword || undefined,
        sort: DEFAULT_SORT
      }
      return { queryKey: orderKeys.list(params), queryFn: (signal: AbortSignal) => listOrders(params, signal) }
    },
    [keyword]
  )

  const buildColumns = React.useCallback(
    (rowOffset: number) => createOrderColumns(handleRowAction, rowOffset),
    [handleRowAction]
  )

  const { query, table, resetPage, resetColumns } = useListTable<OrderResp, PageResp<OrderResp>>({
    buildQuery,
    buildColumns,
    getRowId: row => String(row.id)
  })

  const handleSearch = React.useCallback(
    (next: string) => {
      setKeyword(next)
      resetPage()
    },
    [resetPage]
  )

  const hasActiveFilters = keyword !== ''

  const resetFilters = () => {
    setSearchInput('')
    setKeyword('')
    resetPage()
  }

  const filters = (
    <>
      <TableSearch
        className="col-span-2 h-8 w-full sm:w-64"
        value={searchInput}
        onValueChange={setSearchInput}
        onSearch={handleSearch}
        placeholder="搜索订单号或客户名称"
      />
      {hasActiveFilters ? (
        <Button type="button" variant="ghost" onClick={resetFilters}>
          <RefreshCw />
          重置
        </Button>
      ) : null}
    </>
  )

  const actions = (
    <TableToolbar
      table={table}
      className="w-full xl:w-auto xl:justify-end"
      isRefreshing={query.isFetching && !query.isPending}
      isFullscreen={fullscreen.isFullscreen}
      onRefresh={() => void query.refetch()}
      onToggleFullscreen={fullscreen.toggleFullscreen}
      onResetColumns={resetColumns}
      actions={
        hasPermission('system:order:create') && (
          <Button className="w-full sm:w-auto" onClick={() => setFormTarget({ orderId: null })}>
            <Plus />
            新增订单
          </Button>
        )
      }
    />
  )

  return (
    <>
      <ListPageCard
        title="订单管理"
        description="管理订单与明细，明细随主表一起保存"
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
            fillHeight
            skeletonWidths={SKELETON_WIDTHS}
          />
        </TableFillArea>
      </ListPageCard>

      <OrderFormDrawer
        orderId={formTarget?.orderId ?? null}
        open={formTarget !== null}
        onClose={() => setFormTarget(null)}
      />
      <OrderDetailDrawer orderId={detailOrderId} open={detailOrderId !== null} onClose={() => setDetailOrderId(null)} />
      <OrderDeleteDialog order={deletingOrder} open={deletingOrder !== null} onClose={() => setDeletingOrder(null)} />
    </>
  )
}
