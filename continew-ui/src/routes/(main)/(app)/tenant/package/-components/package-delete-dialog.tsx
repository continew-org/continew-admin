import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deletePackage, packageKeys, type PackageResp } from '@/lib/api/package'
import { tenantKeys } from '@/lib/api/tenant'

interface PackageDeleteDialogProps {
  /** The package being deleted, or `null` before the first one is picked. */
  readonly pkg: PackageResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Confirms deleting one package; the backend rejects one that still has tenants. */
export function PackageDeleteDialog({ pkg, open, onClose }: PackageDeleteDialogProps) {
  const { t } = useI18n()
  const shownPackage = useLastRecord(pkg)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('tenant.deletePackage')}
      description={
        shownPackage ? t('tenant.deletePackageNamed', { name: shownPackage.name }) : t('tenant.confirmDeletePackage')
      }
      disabled={!pkg}
      action={async () => {
        if (pkg) await deletePackage(pkg.id)
      }}
      // The tenant list shows the package name, so it goes stale with the package.
      invalidateKeys={[packageKeys.all, tenantKeys.all]}
    />
  )
}
