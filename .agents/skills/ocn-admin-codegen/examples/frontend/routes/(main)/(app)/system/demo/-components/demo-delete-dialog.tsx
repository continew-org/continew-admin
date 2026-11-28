import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { deleteDemo, demoKeys, type DemoResp } from '@/lib/api/demo'
import { useI18n } from '@/lib/i18n'

interface DemoDeleteDialogProps {
  /** The demo being deleted, or `null` before the first one is picked. */
  readonly demo: DemoResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function DemoDeleteDialog({ demo, open, onClose }: DemoDeleteDialogProps) {
  const { t } = useI18n()
  const shownDemo = useLastRecord(demo)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('demo.delete')}
      description={shownDemo ? t('demo.deleteNamed', { name: shownDemo.name }) : t('crud.confirmDelete')}
      disabled={!demo}
      action={async () => {
        if (demo) await deleteDemo(demo.id)
      }}
      invalidateKeys={[demoKeys.all]}
    />
  )
}
