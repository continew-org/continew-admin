import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { Eye } from 'lucide-react'

import { CopyableText } from '@/components/copyable-text'
import { TagList } from '@/components/data-badge'
import { DetailField, DetailGrid } from '@/components/detail-field'
import { DetailGate } from '@/components/detail-gate'
import { EntityDrawer } from '@/components/entity-drawer'
import { SensitiveText } from '@/components/sensitive-text'
import { StatusCell } from '@/components/status-cell'
import { Skeleton } from '@/components/ui/skeleton'
import { useLastRecord } from '@/hooks/use-last-record'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

import { genderLabel } from './user-display'
import { useUserDetail } from './use-user-detail'

function UserDetailSkeleton() {
  return (
    <DetailGrid>
      <div className="flex flex-col gap-1 sm:col-span-2">
        <Skeleton className="h-3.5 w-10" />
        <Skeleton className="h-5 w-48" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-12" />
        <Skeleton className="h-5 w-28" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-12" />
        <Skeleton className="h-5 w-24" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-10" />
        <Skeleton className="h-5 w-16" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-10" />
        <Skeleton className="h-5 w-16 rounded-full" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-12" />
        <Skeleton className="h-5 w-32" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-10" />
        <Skeleton className="h-5 w-36" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-16" />
        <Skeleton className="h-5 w-28" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-10" />
        <Skeleton className="h-5 w-20" />
      </div>
      <div className="flex flex-col gap-1 sm:col-span-2">
        <Skeleton className="h-3.5 w-10" />
        <Skeleton className="h-8 w-full" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-14" />
        <Skeleton className="h-5 w-28" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-16" />
        <Skeleton className="h-5 w-36" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-14" />
        <Skeleton className="h-5 w-28" />
      </div>
      <div className="flex flex-col gap-1">
        <Skeleton className="h-3.5 w-16" />
        <Skeleton className="h-5 w-36" />
      </div>
    </DetailGrid>
  )
}

function TextDetail({ label, value, className }: { label: string; value: string | null; className?: string }) {
  return (
    <DetailField label={label} className={className}>
      {value || EMPTY_PLACEHOLDER}
    </DetailField>
  )
}

interface UserDetailDrawerProps {
  /** The user to show, or `null` before the first one is picked. */
  readonly userId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

export function UserDetailDrawer({ userId, open, onClose }: UserDetailDrawerProps) {
  const { t } = useI18n()
  // The read-only drawer can reuse the short detail cache; edit and role flows force a fresh read.
  const query = useUserDetail(userId, { enabled: open })

  // Keep the last detail during the close animation; the query key becomes null first.
  const lastDetail = useLastRecord(query.data ?? null)
  const detail = query.data ?? (open ? null : lastDetail)

  return (
    <EntityDrawer open={open} onClose={onClose} title={t('user.details')} icon={<Eye className="size-4" />}>
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        <DetailGate
          query={query}
          data={detail}
          requireFresh={false}
          errorTitle={t('user.loadError')}
          skeleton={<UserDetailSkeleton />}
        >
          {record => (
            <DetailGrid>
              <DetailField label="ID" className="sm:col-span-2">
                <CopyableText value={String(record.id)} label={t('crud.copyId')} />
              </DetailField>
              <DetailField label={t('login.username')}>{record.username}</DetailField>
              <DetailField label={t('profile.nickname')}>{record.nickname}</DetailField>
              <DetailField label={t('profile.gender')}>{genderLabel(record.gender, t)}</DetailField>
              <DetailField label={t('crud.status')}>
                <StatusCell status={record.status} />
              </DetailField>
              {/* The detail endpoint returns plain values (the list one is masked by @JsonMask), so mask here. */}
              <DetailField label={t('user.mobile')}>
                {record.phone ? <SensitiveText value={record.phone} type="phone" /> : EMPTY_PLACEHOLDER}
              </DetailField>
              <DetailField label={t('user.email')}>
                {record.email ? <SensitiveText value={record.email} type="email" /> : EMPTY_PLACEHOLDER}
              </DetailField>
              <TextDetail label={t('user.department')} value={record.deptName} />
              <DetailField label={t('user.roles')}>
                <TagList items={record.roleNames} />
              </DetailField>
              <TextDetail label={t('crud.description')} value={record.description} className="sm:col-span-2" />
              <TextDetail label={t('crud.createdBy')} value={record.createUserString} />
              <TextDetail label={t('crud.updatedBy')} value={record.updateUserString} />
              <TextDetail label={t('crud.createdAt')} value={formatLocalDateTime(record.createTime)} />
              <TextDetail label={t('crud.updatedAt')} value={formatLocalDateTime(record.updateTime)} />
            </DetailGrid>
          )}
        </DetailGate>
      </div>
    </EntityDrawer>
  )
}
