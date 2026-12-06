import { DeleteConfirmDialog } from '@/components/delete-confirm-dialog'
import { useLastRecord } from '@/hooks/use-last-record'
import { useI18n } from '@/lib/i18n'
import { deleteJob, jobKeys, type JobResp } from '@/lib/api/job'

interface JobDeleteDialogProps {
  /** The job being deleted, or `null` before one is picked. */
  readonly job: JobResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Confirms deleting one job. */
export function JobDeleteDialog({ job, open, onClose }: JobDeleteDialogProps) {
  const { t } = useI18n()
  const shownJob = useLastRecord(job)

  return (
    <DeleteConfirmDialog
      open={open}
      onClose={onClose}
      title={t('job.delete')}
      description={shownJob ? t('job.deleteNamed', { name: shownJob.jobName }) : t('job.confirmDelete')}
      disabled={!job}
      action={async () => {
        if (job) await deleteJob(job.id)
      }}
      invalidateKeys={[jobKeys.lists()]}
    />
  )
}
