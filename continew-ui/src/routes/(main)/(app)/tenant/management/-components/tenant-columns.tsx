import { type ColumnDef } from '@tanstack/react-table'
import { Eye, KeyRound, Pen, Trash2 } from 'lucide-react'

import { CopyableText } from '@/components/copyable-text'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { TenantResp } from '@/lib/api/tenant'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { DomainCell, ExpireTimeCell } from './tenant-display'

/** The row actions the table raises. */
export type TenantAction = 'detail' | 'edit' | 'adminPassword' | 'delete'

interface TenantColumnOptions {
  /** The index of the first row on the current page, so 序号 stays continuous. */
  readonly rowOffset: number
  readonly canGet: boolean
  readonly canUpdate: boolean
  readonly canUpdateAdminPassword: boolean
  readonly canDelete: boolean
  readonly onAction: (action: TenantAction, tenant: TenantResp) => void
}

type TextColumnKey =
  | 'name'
  | 'packageName'
  | 'adminUsername'
  | 'description'
  | 'createUserString'
  | 'createTime'
  | 'updateUserString'
  | 'updateTime'

function textColumn(key: TextColumnKey, header: string): ColumnDef<DataTableFeatures, TenantResp> {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => (
      <TextCell
        value={
          key === 'createTime' || key === 'updateTime' ? formatLocalDateTime(row.original[key]) : row.original[key]
        }
      />
    )
  }
}

type RowActionsProps = Omit<TenantColumnOptions, 'rowOffset'> & { readonly tenant: TenantResp }

function RowActions({ tenant, canGet, canUpdate, canUpdateAdminPassword, canDelete, onAction }: RowActionsProps) {
  const { t } = useI18n()
  const hasGroup = canGet && canUpdate
  const hasSecondary = canUpdateAdminPassword || canDelete

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        showMenu={hasGroup || hasSecondary}
        primary={
          canGet ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('tenant.details')}
              title={t('tenant.details')}
              onClick={() => onAction('detail', tenant)}
            >
              <Eye />
            </Button>
          ) : canUpdate ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('tenant.edit')}
              title={t('tenant.edit')}
              onClick={() => onAction('edit', tenant)}
            >
              <Pen />
            </Button>
          ) : undefined
        }
      >
        {hasGroup ? (
          <DropdownMenuGroup>
            <DropdownMenuItem onClick={() => onAction('edit', tenant)}>
              <Pen />
              {t('tenant.edit')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
        {hasGroup && hasSecondary ? <DropdownMenuSeparator /> : null}
        {hasSecondary ? (
          <DropdownMenuGroup>
            {canUpdateAdminPassword ? (
              <DropdownMenuItem onClick={() => onAction('adminPassword', tenant)}>
                <KeyRound />
                {t('tenant.adminPassword')}
              </DropdownMenuItem>
            ) : null}
            {canDelete ? (
              <DropdownMenuItem
                variant="destructive"
                disabled={Boolean(tenant.disabled)}
                onClick={() => onAction('delete', tenant)}
              >
                <Trash2 />
                {t('crud.delete')}
              </DropdownMenuItem>
            ) : null}
          </DropdownMenuGroup>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the column set of the tenant table, in the order of the Vue client's page. */
export function createTenantColumns(
  { rowOffset, canGet, canUpdate, canUpdateAdminPassword, canDelete, onAction }: TenantColumnOptions,
  t: Translator
) {
  const columns: ColumnDef<DataTableFeatures, TenantResp>[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'code',
      header: t('crud.code'),
      cell: ({ row }) => <CopyableText value={row.original.code} />
    },
    textColumn('name', t('crud.name')),
    textColumn('packageName', t('tenant.package')),
    {
      accessorKey: 'domain',
      header: t('crud.domain'),
      cell: ({ row }) => <DomainCell domain={row.original.domain} />
    },
    {
      accessorKey: 'expireTime',
      header: t('tenant.expires'),
      cell: ({ row }) => <ExpireTimeCell value={row.original.expireTime} />
    },
    textColumn('adminUsername', t('tenant.admin')),
    {
      accessorKey: 'status',
      header: () => <div>{t('crud.status')}</div>,
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    textColumn('description', t('crud.description')),
    textColumn('createUserString', t('crud.createdBy')),
    textColumn('createTime', t('crud.createdAt')),
    textColumn('updateUserString', t('crud.updatedBy')),
    textColumn('updateTime', t('crud.updatedAt'))
  ]

  if (canGet || canUpdate || canUpdateAdminPassword || canDelete) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => (
        <RowActions
          tenant={row.original}
          canGet={canGet}
          canUpdate={canUpdate}
          canUpdateAdminPassword={canUpdateAdminPassword}
          canDelete={canDelete}
          onAction={onAction}
        />
      )
    })
  }

  return columns
}
