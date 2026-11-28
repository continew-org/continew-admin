import type { ColumnDef } from '@tanstack/react-table'

import { Eye, KeyRound, PenLine, ShieldCheck, Trash2, Users } from 'lucide-react'

import { FlagBadge, TypeBadge, type TypeTone } from '@/components/data-badge'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import { DATA_SCOPE_KEYS, type DataScope, type RoleResp } from '@/lib/api/role'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'

/** The row actions the table raises. */
export type RoleAction = 'detail' | 'edit' | 'permission' | 'members' | 'delete'

const DATA_SCOPE_TONES: Record<DataScope, TypeTone> = {
  1: 'blue',
  2: 'teal',
  3: 'teal',
  4: 'neutral',
  5: 'violet'
}

export function DataScopeBadge({ scope }: { scope: DataScope }) {
  const { t } = useI18n()
  return <TypeBadge tone={DATA_SCOPE_TONES[scope]} label={t(DATA_SCOPE_KEYS[scope])} />
}

type TextColumnKey = 'description' | 'createUserString' | 'createTime' | 'updateUserString' | 'updateTime'

function textColumn(key: TextColumnKey, header: string, className?: string): ColumnDef<DataTableFeatures, RoleResp> {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => (
      <span className={className}>
        {(key === 'createTime' || key === 'updateTime' ? formatLocalDateTime(row.original[key]) : row.original[key]) ||
          EMPTY_PLACEHOLDER}
      </span>
    )
  }
}

function RowActions({ role, onAction }: { role: RoleResp; onAction: (action: RoleAction, role: RoleResp) => void }) {
  const { t } = useI18n()
  const isSystem = Boolean(role.isSystem)

  return (
    <RowActionsMenu
      primary={
        <Button
          variant="ghost"
          size="icon-sm"
          aria-label={t('role.details')}
          title={t('role.details')}
          onClick={() => onAction('detail', role)}
        >
          <Eye />
        </Button>
      }
    >
      <DropdownMenuGroup>
        <DropdownMenuItem disabled={isSystem} onClick={() => onAction('edit', role)}>
          <PenLine />
          {t('role.edit')}
        </DropdownMenuItem>
        <DropdownMenuItem disabled={isSystem} onClick={() => onAction('permission', role)}>
          <KeyRound />
          {t('role.permissions')}
        </DropdownMenuItem>
        <DropdownMenuItem disabled={isSystem} onClick={() => onAction('members', role)}>
          <Users />
          {t('role.users')}
        </DropdownMenuItem>
      </DropdownMenuGroup>
      <DropdownMenuSeparator />
      <DropdownMenuItem variant="destructive" disabled={isSystem} onClick={() => onAction('delete', role)}>
        <Trash2 />
        {t('crud.delete')}
      </DropdownMenuItem>
    </RowActionsMenu>
  )
}

/** Builds the role table columns; the serial number follows the row's index in the full data set. */
export function createRoleColumns(
  onAction: (action: RoleAction, role: RoleResp) => void,
  t: Translator
): ColumnDef<DataTableFeatures, RoleResp>[] {
  return [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <span className="tabular-nums">{row.index + 1}</span>
    },
    {
      accessorKey: 'name',
      header: t('role.name'),
      cell: ({ row }) => (
        <div className="flex items-center gap-2">
          <span>{row.original.name}</span>
          <FlagBadge active={row.original.isSystem} activeLabel={t('crud.builtIn')} icon={<ShieldCheck />} />
        </div>
      )
    },
    {
      accessorKey: 'code',
      header: t('role.code'),
      cell: ({ row }) => <span>{row.original.code}</span>
    },
    {
      accessorKey: 'dataScope',
      header: t('role.scope'),
      cell: ({ row }) => <DataScopeBadge scope={row.original.dataScope} />
    },
    {
      accessorKey: 'sort',
      header: t('crud.sort'),
      cell: ({ row }) => <span className="tabular-nums">{row.original.sort}</span>
    },
    textColumn('description', t('crud.description'), 'inline-block max-w-50 truncate'),
    textColumn('createUserString', t('crud.createdBy')),
    textColumn('createTime', t('crud.createdAt'), 'tabular-nums'),
    textColumn('updateUserString', t('crud.updatedBy')),
    textColumn('updateTime', t('crud.updatedAt'), 'tabular-nums'),
    {
      id: 'actions',
      header: t('crud.actions'),
      enableHiding: false,
      cell: ({ row }) => <RowActions role={row.original} onAction={onAction} />
    }
  ]
}
