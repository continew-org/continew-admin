import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteTenant, tenantKeys, type TenantResp } from '@/lib/api/tenant'

interface TenantDeleteDialogProps {
  /** The tenant being deleted, or `null` before the first one is picked. */
  readonly tenant: TenantResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Confirms deleting one tenant; the request also clears every row it owns. */
export function TenantDeleteDialog({ tenant, open, onClose }: TenantDeleteDialogProps) {
  const { t } = useI18n()
  const shownTenant = useLastRecord(tenant)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('tenant.delete')}
      description={
        shownTenant
          ? t('tenant.deleteNamed', { name: shownTenant.name, code: shownTenant.code })
          : t('tenant.confirmDelete')
      }
      disabled={!tenant}
      action={async () => {
        if (tenant) await deleteTenant(tenant.id)
      }}
      invalidateKeys={[tenantKeys.all]}
    />
  )
}
