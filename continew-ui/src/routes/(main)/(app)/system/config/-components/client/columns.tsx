import type { ColumnDef } from '@tanstack/react-table'
import { Eye, PenLine, Trash2 } from 'lucide-react'

import { CopyButton } from '@/components/copy-button'
import { FlagBadge, TagList, TypeBadge, type TypeTone } from '@/components/data-badge'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { ClientResp } from '@/lib/api/client'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { toLabelMap } from '../use-dict-options'

export function getAuthTypeOptions(t: Translator) {
  return [
    { label: t('client.auth.account'), value: 'ACCOUNT' },
    { label: t('client.auth.sms'), value: 'SMS' },
    { label: t('client.auth.email'), value: 'EMAIL' },
    { label: t('client.auth.social'), value: 'SOCIAL' }
  ]
}

export function getRefreshTokenModeOptions(t: Translator) {
  return [
    { label: t('client.mode.cookie'), value: 'COOKIE' },
    { label: t('client.mode.body'), value: 'BODY' }
  ]
}

export function getRefreshTokenModeMap(t: Translator) {
  return toLabelMap(getRefreshTokenModeOptions(t))
}

export function getReplacedRangePresets(t: Translator) {
  return [
    { label: t('client.range.client'), value: 'CURR_CLIENT_ID' },
    { label: t('client.range.current'), value: 'CURR_DEVICE_TYPE' },
    { label: t('client.range.all'), value: 'ALL_DEVICE_TYPE' }
  ]
}

/** The built-in account type, kept selectable when the registered account types fail to load. */
export function getAccountTypePresets(t: Translator) {
  return [{ label: t('client.accountType.sysUser'), value: 'SYS_USER' }]
}

export function getLogoutModePresets(t: Translator) {
  return [
    { label: t('client.logout'), value: 'LOGOUT' },
    { label: t('client.kick'), value: 'KICKOUT' },
    { label: t('client.replace'), value: 'REPLACED' }
  ]
}

const CLIENT_TYPE_TONES: Record<string, TypeTone> = {
  PC: 'blue',
  APP: 'teal',
  MINI: 'amber',
  WEB: 'violet'
}

export type ClientAction = 'detail' | 'edit' | 'delete'

function ClientIdCell({ clientId }: { clientId: string }) {
  const { t } = useI18n()
  return (
    <div className="flex items-center gap-1.5 text-foreground">
      <span className="truncate">{clientId}</span>
      <CopyButton
        value={clientId}
        label={t('client.copyId')}
        successMessage={t('client.idCopied')}
        className="size-6 text-muted-foreground transition-colors hover:text-foreground"
      />
    </div>
  )
}

function RowActions({
  client,
  onAction
}: {
  client: ClientResp
  onAction: (action: ClientAction, client: ClientResp) => void
}) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const isLocked = Boolean(client.disabled)
  const canDetail = hasPermission('system:client:get')
  const canUpdate = hasPermission('system:client:update')
  const canDelete = hasPermission('system:client:delete')
  const canEditInMenu = canDetail && canUpdate

  if (!canDetail && !canUpdate && !canDelete) {
    return null
  }

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        showMenu={canEditInMenu || canDelete}
        primary={
          canDetail ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('client.details')}
              title={t('client.details')}
              onClick={() => onAction('detail', client)}
            >
              <Eye />
            </Button>
          ) : canUpdate ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('client.edit')}
              title={t('client.edit')}
              disabled={isLocked}
              onClick={() => onAction('edit', client)}
            >
              <PenLine />
            </Button>
          ) : undefined
        }
      >
        {canEditInMenu ? (
          <DropdownMenuGroup>
            <DropdownMenuItem disabled={isLocked} onClick={() => onAction('edit', client)}>
              <PenLine />
              {t('client.edit')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
        {canEditInMenu && canDelete ? <DropdownMenuSeparator /> : null}
        {canDelete ? (
          <DropdownMenuGroup>
            <DropdownMenuItem variant="destructive" disabled={isLocked} onClick={() => onAction('delete', client)}>
              <Trash2 />
              {t('crud.delete')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

export interface ClientColumnOptions {
  readonly clientTypeMap: Record<string, string>
  readonly authTypeMap: Record<string, string>
  readonly replacedRangeMap: Record<string, string>
  readonly logoutModeMap: Record<string, string>
  readonly onAction: (action: ClientAction, client: ClientResp) => void
}

export function createClientColumns(
  options: ClientColumnOptions,
  rowOffset: number,
  t: Translator
): ColumnDef<DataTableFeatures, ClientResp>[] {
  const { clientTypeMap, authTypeMap, replacedRangeMap, logoutModeMap, onAction } = options
  const refreshModes = getRefreshTokenModeMap(t)

  return [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'name',
      header: t('client.name'),
      cell: ({ row }) => <TextCell value={row.original.name} className="font-medium" />
    },
    {
      accessorKey: 'clientKey',
      header: t('client.key'),
      cell: ({ row }) => <TextCell value={row.original.clientKey} />
    },
    {
      accessorKey: 'clientId',
      header: t('client.id'),
      enableHiding: false,
      cell: ({ row }) => <ClientIdCell clientId={row.original.clientId} />
    },
    {
      accessorKey: 'clientType',
      header: t('client.type'),
      cell: ({ row }) => (
        <TypeBadge
          tone={CLIENT_TYPE_TONES[row.original.clientType] ?? 'neutral'}
          label={clientTypeMap[row.original.clientType] || row.original.clientType}
        />
      )
    },
    {
      accessorKey: 'authType',
      header: t('client.authTypes'),
      cell: ({ row }) => (
        <TagList items={(row.original.authType ?? []).map(authType => authTypeMap[authType] || authType)} max={1} />
      )
    },
    {
      id: 'accessBoundary',
      header: t('client.boundary'),
      cell: ({ row }) => {
        const { accessPath, denyPath, ipWhitelist } = row.original
        const items: string[] = []
        if ((accessPath?.length ?? 0) > 0 || (denyPath?.length ?? 0) > 0) items.push(t('client.boundaryPath'))
        if ((ipWhitelist?.length ?? 0) > 0) items.push(t('client.boundaryIp'))
        return <TagList items={items} />
      }
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'activeTimeout',
      header: t('client.activeTimeout'),
      cell: ({ row }) => {
        const val = row.original.activeTimeout
        return <span>{val === -1 ? t('crud.unlimited') : t('date.secondsValue', { count: val })}</span>
      }
    },
    {
      accessorKey: 'timeout',
      header: t('client.timeout'),
      cell: ({ row }) => {
        const val = row.original.timeout
        return <span>{val === -1 ? t('date.never') : t('date.secondsValue', { count: val })}</span>
      }
    },
    {
      accessorKey: 'refreshTokenTimeout',
      header: t('client.refreshTimeout'),
      cell: ({ row }) => {
        const val = row.original.refreshTokenTimeout
        return <span>{val ? t('date.secondsValue', { count: val }) : EMPTY_PLACEHOLDER}</span>
      }
    },
    {
      accessorKey: 'refreshTokenMode',
      header: t('client.refreshMode'),
      cell: ({ row }) => {
        const mode = row.original.refreshTokenMode
        const text = mode ? refreshModes[mode] || mode : EMPTY_PLACEHOLDER
        return <span className="text-sm">{text}</span>
      }
    },
    {
      accessorKey: 'isConcurrent',
      header: t('client.concurrent'),
      cell: ({ row }) => (
        <FlagBadge
          active={row.original.isConcurrent}
          activeLabel={t('client.allow')}
          inactiveLabel={t('client.exclusive')}
        />
      )
    },
    {
      accessorKey: 'replacedRange',
      header: t('client.replaceRange'),
      cell: ({ row }) => {
        const val = row.original.replacedRange
        const text = val ? replacedRangeMap[val] || val : EMPTY_PLACEHOLDER
        return <span className="text-sm">{text}</span>
      }
    },
    {
      accessorKey: 'maxLoginCount',
      header: t('client.sessionCount'),
      cell: ({ row }) => {
        const val = row.original.maxLoginCount
        if (val === -1) return <span className="text-sm">{t('crud.unlimited')}</span>
        if (val !== undefined && val !== null) return <span>{t('client.sessionsValue', { count: val })}</span>
        return <span className="text-sm">{EMPTY_PLACEHOLDER}</span>
      }
    },
    {
      accessorKey: 'overflowLogoutMode',
      header: t('client.overflowMode'),
      cell: ({ row }) => {
        const val = row.original.overflowLogoutMode
        const text = val ? logoutModeMap[val] || val : EMPTY_PLACEHOLDER
        return <span className="text-sm">{text}</span>
      }
    },
    {
      accessorKey: 'createUserString',
      header: t('crud.createdBy'),
      cell: ({ row }) => <TextCell value={row.original.createUserString} />
    },
    {
      accessorKey: 'createTime',
      header: t('crud.createdAt'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.createTime)} />
    },
    {
      accessorKey: 'updateUserString',
      header: t('crud.updatedBy'),
      cell: ({ row }) => <TextCell value={row.original.updateUserString} />
    },
    {
      accessorKey: 'updateTime',
      header: t('crud.updatedAt'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.updateTime)} />
    },
    {
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions client={row.original} onAction={onAction} />
    }
  ]
}
