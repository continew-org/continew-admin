import { Smartphone } from 'lucide-react'

import { CopyableText } from '@/components/copyable-text'
import { DetailField, DetailGrid } from '@/components/detail-field'
import { TagList } from '@/components/data-badge'
import { EntityDrawer } from '@/components/entity-drawer'
import { StatusCell } from '@/components/status-cell'
import { Badge } from '@/components/ui/badge'
import { useLastRecord } from '@/hooks/use-last-record'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { ClientResp } from '@/lib/api/client'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

import { getRefreshTokenModeMap } from './columns'

interface ClientDetailDrawerProps {
  readonly client: ClientResp | null
  readonly open: boolean
  readonly clientTypeMap: Record<string, string>
  readonly accountTypeMap: Record<string, string>
  readonly authTypeMap: Record<string, string>
  readonly replacedRangeMap: Record<string, string>
  readonly logoutModeMap: Record<string, string>
  readonly onClose: () => void
}

export function ClientDetailDrawer({
  client,
  open,
  clientTypeMap,
  accountTypeMap,
  authTypeMap,
  replacedRangeMap,
  logoutModeMap,
  onClose
}: ClientDetailDrawerProps) {
  const { t } = useI18n()
  // Keep the last client during the close animation, where `client` is already null.
  const detail = useLastRecord(client)

  return (
    // Keep the Drawer mounted while closed so the first open still plays its enter transition; guard the body instead.
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t('client.details')}
      icon={<Smartphone className="size-4" />}
      width={32}
    >
      {detail ? (
        <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
          <DetailGrid>
            <DetailField label="ID">{detail.id}</DetailField>
            <DetailField label={t('client.id')} className="sm:col-span-2">
              <CopyableText
                value={detail.clientId}
                label={t('client.copyId')}
                successMessage={t('client.idCopied')}
                className="break-all"
              />
            </DetailField>
            <DetailField label={t('client.name')}>
              <span>{detail.name || EMPTY_PLACEHOLDER}</span>
            </DetailField>
            <DetailField label={t('client.key')}>
              <span>{detail.clientKey || EMPTY_PLACEHOLDER}</span>
            </DetailField>
            <DetailField label={t('client.accessPath')} className="sm:col-span-2">
              <TagList items={detail.accessPath ?? []} />
            </DetailField>
            <DetailField label={t('client.denyPath')} className="sm:col-span-2">
              <TagList items={detail.denyPath ?? []} />
            </DetailField>
            <DetailField label={t('client.ipWhitelist')} className="sm:col-span-2">
              <TagList items={detail.ipWhitelist ?? []} />
            </DetailField>
            <DetailField label={t('client.strictBinding')}>
              <Badge variant={detail.strictClientBinding ? 'default' : 'secondary'} className="font-normal">
                {detail.strictClientBinding ? t('crud.enabled') : t('crud.disabled')}
              </Badge>
            </DetailField>
            <DetailField label={t('client.type')} className="sm:col-span-2">
              <Badge variant="outline">{clientTypeMap[detail.clientType] || detail.clientType}</Badge>
            </DetailField>
            <DetailField label={t('client.accountType')} className="sm:col-span-2">
              <Badge variant="outline">
                {accountTypeMap[detail.accountType ?? 'SYS_USER'] || detail.accountType || 'SYS_USER'}
              </Badge>
            </DetailField>
            <DetailField label={t('client.authTypes')} className="sm:col-span-2">
              <div className="flex items-center gap-1 overflow-x-auto whitespace-nowrap">
                {detail.authType?.map(authType => (
                  <Badge key={authType} variant="secondary" className="shrink-0 font-normal whitespace-nowrap">
                    {authTypeMap[authType] || authType}
                  </Badge>
                ))}
              </div>
            </DetailField>
            <DetailField label={t('client.activeTimeout')}>
              <span>
                {detail.activeTimeout === -1
                  ? t('crud.unlimited')
                  : t('date.secondsValue', { count: detail.activeTimeout })}
              </span>
            </DetailField>
            <DetailField label={t('client.timeout')}>
              <span>{detail.timeout === -1 ? t('date.never') : t('date.secondsValue', { count: detail.timeout })}</span>
            </DetailField>
            <DetailField label={t('client.refreshTimeout')}>
              <span>
                {detail.refreshTokenTimeout
                  ? t('date.secondsValue', { count: detail.refreshTokenTimeout })
                  : EMPTY_PLACEHOLDER}
              </span>
            </DetailField>
            <DetailField label={t('client.refreshMode')}>
              <span>
                {detail.refreshTokenMode
                  ? getRefreshTokenModeMap(t)[detail.refreshTokenMode] || detail.refreshTokenMode
                  : EMPTY_PLACEHOLDER}
              </span>
            </DetailField>
            <DetailField label={t('crud.status')} className="sm:col-span-2">
              <StatusCell status={detail.status} />
            </DetailField>
            <DetailField label={t('client.concurrent')}>
              <Badge variant={detail.isConcurrent ? 'default' : 'secondary'} className="font-normal">
                {detail.isConcurrent ? t('client.allow') : t('client.exclusive')}
              </Badge>
            </DetailField>
            <DetailField label={t('client.replaceRange')}>
              <span>
                {detail.replacedRange
                  ? replacedRangeMap[detail.replacedRange] || detail.replacedRange
                  : EMPTY_PLACEHOLDER}
              </span>
            </DetailField>
            <DetailField label={t('client.sessionCount')}>
              <span>
                {detail.maxLoginCount === -1
                  ? t('crud.unlimited')
                  : detail.maxLoginCount !== undefined && detail.maxLoginCount !== null
                    ? t('client.sessionsValue', { count: detail.maxLoginCount })
                    : EMPTY_PLACEHOLDER}
              </span>
            </DetailField>
            <DetailField label={t('client.overflowMode')}>
              <span>
                {detail.overflowLogoutMode
                  ? logoutModeMap[detail.overflowLogoutMode] || detail.overflowLogoutMode
                  : EMPTY_PLACEHOLDER}
              </span>
            </DetailField>
            <DetailField label={t('crud.createdBy')}>{detail.createUserString || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('crud.createdAt')}>
              {formatLocalDateTime(detail.createTime) || EMPTY_PLACEHOLDER}
            </DetailField>
            <DetailField label={t('crud.updatedBy')}>{detail.updateUserString || EMPTY_PLACEHOLDER}</DetailField>
            <DetailField label={t('crud.updatedAt')}>
              {formatLocalDateTime(detail.updateTime) || EMPTY_PLACEHOLDER}
            </DetailField>
          </DetailGrid>
        </div>
      ) : null}
    </EntityDrawer>
  )
}
