import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { deleteOrder, orderKeys, type OrderResp } from '@/lib/api/order'

interface OrderDeleteDialogProps {
  /** The order being deleted, or `null` before the first one is picked. */
  readonly order: OrderResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function OrderDeleteDialog({ order, open, onClose }: OrderDeleteDialogProps) {
  const shownOrder = useLastRecord(order)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title="删除订单"
      description={
        shownOrder
          ? `是否确定删除订单「${shownOrder.orderNo}」？删除后将同时删除明细，且不可恢复`
          : '是否确定删除该订单？删除后将同时删除明细，且不可恢复'
      }
      disabled={!order}
      action={async () => {
        if (order) await deleteOrder(order.id)
      }}
      invalidateKeys={[orderKeys.all]}
    />
  )
}
