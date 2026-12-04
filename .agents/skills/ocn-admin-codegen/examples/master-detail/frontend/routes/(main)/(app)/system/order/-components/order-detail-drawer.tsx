import { ShoppingCart } from 'lucide-react'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { StatusCell } from '@/components/status-cell'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { useDetailQuery } from '@/hooks/use-detail-query'
import { getOrder, orderKeys } from '@/lib/api/order'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

function OrderDetailSkeleton() {
  return (
    <DetailGrid>
      {Array.from({ length: 6 }, (_, index) => (
        <div key={index} className="flex flex-col gap-1">
          <Skeleton className="h-3.5 w-12" />
          <Skeleton className="h-5 w-24" />
        </div>
      ))}
    </DetailGrid>
  )
}

interface OrderDetailDrawerProps {
  /** The order to show, or `null` before the first one is picked. */
  readonly orderId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Shows the order header and its detail rows in a read-only drawer. */
export function OrderDetailDrawer({ orderId, open, onClose }: OrderDetailDrawerProps) {
  const query = useDetailQuery(orderKeys.detail(orderId), getOrder, orderId, { enabled: open })
  const detail = query.data

  return (
    <EntityDrawer open={open} onClose={onClose} title="订单详情" icon={<ShoppingCart className="size-4" />} width={48}>
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-5">
        {query.isPending ? (
          <OrderDetailSkeleton />
        ) : query.isError || !detail ? (
          <QueryState state="error" onRetry={() => void query.refetch()} />
        ) : (
          <DetailGrid>
            <DetailField label="订单号">{detail.orderNo || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label="客户名称">{detail.customerName || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label="下单时间">{detail.orderTime || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label="订单金额">{Number(detail.amount).toFixed(2)}</DetailField>
            <DetailField label="状态">
              <StatusCell status={detail.status} />
            </DetailField>
            <DetailField label="创建时间">{detail.createTime || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label="订单明细" className="sm:col-span-2">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>商品名称</TableHead>
                    <TableHead>数量</TableHead>
                    <TableHead>单价</TableHead>
                    <TableHead>小计</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {detail.items.length > 0 ? (
                    detail.items.map(item => (
                      <TableRow key={item.id}>
                        <TableCell>{item.productName}</TableCell>
                        <TableCell>{item.quantity}</TableCell>
                        <TableCell>{Number(item.price).toFixed(2)}</TableCell>
                        <TableCell>{(item.quantity * Number(item.price)).toFixed(2)}</TableCell>
                      </TableRow>
                    ))
                  ) : (
                    <TableRow>
                      <TableCell colSpan={4} className="text-center text-muted-foreground">
                        暂无明细
                      </TableCell>
                    </TableRow>
                  )}
                </TableBody>
              </Table>
            </DetailField>
          </DetailGrid>
        )}
      </div>
    </EntityDrawer>
  )
}
