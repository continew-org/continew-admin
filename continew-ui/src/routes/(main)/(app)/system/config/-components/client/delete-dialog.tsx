import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteClients, type ClientResp } from '@/lib/api/client'
import { clientKeys } from '@/lib/query-keys'

interface ClientDeleteDialogProps {
  readonly client: ClientResp | null
  readonly open: boolean
  readonly onClose: () => void
}

export function ClientDeleteDialog({ client, open, onClose }: ClientDeleteDialogProps) {
  const { t } = useI18n()
  // Keep the client named after the dialog starts closing and `client` is already null.
  const shownClient = useLastRecord(client)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('client.confirmDelete')}
      description={t('client.deleteNamed', { name: shownClient?.name || shownClient?.clientId || '' })}
      disabled={!client}
      action={async () => {
        if (client) await deleteClients([client.id])
      }}
      invalidateKeys={[clientKeys.all]}
      successMessage={t('client.deleted')}
    />
  )
}
