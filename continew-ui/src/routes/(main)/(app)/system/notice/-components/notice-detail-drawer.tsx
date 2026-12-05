import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { FileText } from 'lucide-react'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { Skeleton } from '@/components/ui/skeleton'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

import { NoticeMethodTags, NoticeStatusBadge, NoticeTypeBadge, noticeOptionLabel } from './notice-display'
import { useNoticeDetail } from './use-notice-detail'
import { useNoticeDicts } from './use-notice-dicts'

function NoticeDetailSkeleton() {
  return (
    <DetailGrid>
      {Array.from({ length: 13 }, (_, index) => (
        <div key={index} className="flex flex-col gap-1">
          <Skeleton className="h-3.5 w-12" />
          <Skeleton className="h-5 w-24" />
        </div>
      ))}
    </DetailGrid>
  )
}

function TextDetail({ label, value, className }: { label: string; value?: string | null; className?: string }) {
  return (
    <DetailField label={label} className={className}>
      {value || EMPTY_PLACEHOLDER}
    </DetailField>
  )
}

interface NoticeDetailDrawerProps {
  /** The notice to show, or `null` before the first one is picked. */
  readonly noticeId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** The Vue DetailDrawer's fields, laid out as a two-column drawer. */
export function NoticeDetailDrawer({ noticeId, open, onClose }: NoticeDetailDrawerProps) {
  const { t } = useI18n()
  const dicts = useNoticeDicts()
  const query = useNoticeDetail(noticeId, { enabled: open })
  const detail = query.data

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t('notice.details')}
      icon={<FileText className="size-4" />}
      width={40}
    >
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-5">
        {query.isPending ? (
          <NoticeDetailSkeleton />
        ) : query.isError || !detail ? (
          <QueryState state="error" onRetry={() => void query.refetch()} />
        ) : (
          <DetailGrid>
            <DetailField label="ID" className="sm:col-span-2">
              {detail.id}
            </DetailField>
            <TextDetail label={t('crud.title')} value={detail.title} />
            <DetailField label={t('notice.category')}>
              <NoticeTypeBadge type={detail.type} options={dicts.typeOptions} />
            </DetailField>
            <DetailField label={t('notice.scope')}>
              {noticeOptionLabel(dicts.scopeOptions, detail.noticeScope)}
            </DetailField>
            <DetailField label={t('notice.methods')}>
              <NoticeMethodTags methods={detail.noticeMethods} options={dicts.methodOptions} />
            </DetailField>
            <DetailField label={t('notice.scheduled')}>{detail.isTiming ? t('crud.yes') : t('crud.no')}</DetailField>
            <TextDetail label={t('notice.publishTime')} value={formatLocalDateTime(detail.publishTime)} />
            <DetailField label={t('notice.isPinned')}>{detail.isTop ? t('crud.yes') : t('crud.no')}</DetailField>
            <DetailField label={t('crud.status')}>
              <NoticeStatusBadge status={detail.status} options={dicts.statusOptions} />
            </DetailField>
            <TextDetail label={t('crud.createdBy')} value={detail.createUserString} />
            <TextDetail label={t('crud.createdAt')} value={formatLocalDateTime(detail.createTime)} />
            <TextDetail label={t('crud.updatedBy')} value={detail.updateUserString} />
            <TextDetail label={t('crud.updatedAt')} value={formatLocalDateTime(detail.updateTime)} />
          </DetailGrid>
        )}
      </div>
    </EntityDrawer>
  )
}
