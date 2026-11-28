import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteNotice, noticeKeys, type NoticeResp } from '@/lib/api/notice'

interface NoticeDeleteDialogProps {
  /** The notice being deleted, or `null` before the first one is picked. */
  readonly notice: NoticeResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function NoticeDeleteDialog({ notice, open, onClose }: NoticeDeleteDialogProps) {
  const { t } = useI18n()
  const shownNotice = useLastRecord(notice)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('notice.delete')}
      description={
        shownNotice ? t('notice.confirmDelete', { title: shownNotice.title }) : t('notice.confirmDeleteUnknown')
      }
      disabled={!notice}
      action={async () => {
        if (notice) await deleteNotice(notice.id)
      }}
      invalidateKeys={[noticeKeys.all]}
    />
  )
}
