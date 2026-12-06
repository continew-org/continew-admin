import type { ColumnDef } from '@tanstack/react-table'
import { Eye, Pen, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { PackageResp } from '@/lib/api/package'
import type { DataTableFeatures } from '@/lib/data-table-features'

type PackageColumn = ColumnDef<DataTableFeatures, PackageResp>
type TextColumnKey = 'name' | 'description' | 'createUserString' | 'createTime' | 'updateUserString' | 'updateTime'

/** The row actions the table raises. */
export type PackageAction = 'detail' | 'edit' | 'delete'

/** Labels for the columns whose header is a node, which the hide-columns menu cannot read. */
export function getPackageColumnLabels(t: Translator): Record<string, string> {
  return {
    status: t('crud.status'),
    sort: t('crud.sort')
  }
}

interface PackageColumnOptions {
  /** The index of the first row on the current page, so 序号 stays continuous. */
  readonly rowOffset: number
  readonly canGet: boolean
  readonly canUpdate: boolean
  readonly canDelete: boolean
  readonly onAction: (action: PackageAction, pkg: PackageResp) => void
}

function textColumn(key: TextColumnKey, header: string): PackageColumn {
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

function RowActions({
  pkg,
  canGet,
  canUpdate,
  canDelete,
  onAction
}: {
  pkg: PackageResp
  canGet: boolean
  canUpdate: boolean
  canDelete: boolean
  onAction: (action: PackageAction, pkg: PackageResp) => void
}) {
  const { t } = useI18n()
  const hasGroup = canGet && canUpdate

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        showMenu={hasGroup || canDelete}
        primary={
          canGet ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('tenant.packageDetails')}
              title={t('tenant.packageDetails')}
              onClick={() => onAction('detail', pkg)}
            >
              <Eye />
            </Button>
          ) : canUpdate ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('tenant.editPackage')}
              title={t('tenant.editPackage')}
              onClick={() => onAction('edit', pkg)}
            >
              <Pen />
            </Button>
          ) : undefined
        }
      >
        {hasGroup ? (
          <DropdownMenuGroup>
            <DropdownMenuItem onClick={() => onAction('edit', pkg)}>
              <Pen />
              {t('tenant.editPackage')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
        {hasGroup && canDelete ? <DropdownMenuSeparator /> : null}
        {canDelete ? (
          <DropdownMenuGroup>
            <DropdownMenuItem
              variant="destructive"
              disabled={Boolean(pkg.disabled)}
              onClick={() => onAction('delete', pkg)}
            >
              <Trash2 />
              {t('crud.delete')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

export function createPackageColumns(
  { rowOffset, canGet, canUpdate, canDelete, onAction }: PackageColumnOptions,
  t: Translator
) {
  const columns: PackageColumn[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => (
        <div className="text-center text-sm text-muted-foreground tabular-nums">{rowOffset + row.index + 1}</div>
      )
    },
    textColumn('name', t('crud.name')),
    {
      accessorKey: 'status',
      header: () => <div className="text-center">{t('crud.status')}</div>,
      cell: ({ row }) => (
        <div className="flex justify-center">
          <StatusCell status={row.original.status} />
        </div>
      )
    },
    {
      accessorKey: 'sort',
      header: () => <div className="text-center">{t('crud.sort')}</div>,
      cell: ({ row }) => <div className="text-center text-sm tabular-nums">{row.original.sort}</div>
    },
    textColumn('description', t('crud.description')),
    textColumn('createUserString', t('crud.createdBy')),
    textColumn('createTime', t('crud.createdAt')),
    textColumn('updateUserString', t('crud.updatedBy')),
    textColumn('updateTime', t('crud.updatedAt'))
  ]

  if (canGet || canUpdate || canDelete) {
    columns.push({
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => (
        <RowActions
          pkg={row.original}
          canGet={canGet}
          canUpdate={canUpdate}
          canDelete={canDelete}
          onAction={onAction}
        />
      )
    })
  }

  return columns
}
