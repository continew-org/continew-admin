import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteFiles, type FileResp } from '@/lib/api/file'

interface FileDeleteDialogProps {
  readonly file: FileResp | null
  readonly open: boolean
  readonly onClose: () => void
  readonly onCompleted: () => void
}

/** Confirms deleting one file or folder. */
export function FileDeleteDialog({ file, open, onClose, onCompleted }: FileDeleteDialogProps) {
  const { t } = useI18n()
  const shownFile = useLastRecord(file)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={shownFile?.type === 0 ? t('file.deleteFolder') : t('file.deleteFile')}
      description={
        shownFile
          ? t(shownFile.type === 0 ? 'file.confirmDeleteFolder' : 'file.confirmDeleteFile', {
              name: shownFile.originalName
            })
          : t('file.confirmDeleteUnknown')
      }
      disabled={!file}
      action={async () => {
        if (file) await deleteFiles([file.id])
      }}
      onSuccess={onCompleted}
    />
  )
}
