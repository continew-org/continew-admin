import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { ColumnDef } from '@tanstack/react-table'

import { Building2, ChevronRight, PenLine, Plus, Trash2 } from 'lucide-react'

import { FlagBadge } from '@/components/data-badge'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import type { DeptResp } from '@/lib/api/dept'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { cn } from 'cn'

export type DeptAction = 'edit' | 'add-child' | 'delete'

type TextColumnKey = 'description' | 'createUserString' | 'createTime' | 'updateUserString' | 'updateTime'

function textColumn(key: TextColumnKey, header: string): ColumnDef<DataTableFeatures, DeptResp> {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => (
      <span>
        {(key === 'createTime' || key === 'updateTime' ? formatLocalDateTime(row.original[key]) : row.original[key]) ||
          EMPTY_PLACEHOLDER}
      </span>
    )
  }
}

function RowActions({ dept, onAction }: { dept: DeptResp; onAction: (action: DeptAction, dept: DeptResp) => void }) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const canUpdate = hasPermission('system:dept:update')
  const canCreate = hasPermission('system:dept:create')
  const canDelete = hasPermission('system:dept:delete')

  if (dept.navigationOnly) {
    return <div className="h-8" />
  }

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        primary={
          canUpdate ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('dept.edit')}
              title={t('dept.edit')}
              onClick={() => onAction('edit', dept)}
            >
              <PenLine />
            </Button>
          ) : undefined
        }
        showMenu={canCreate || canDelete}
      >
        {canCreate && (
          <DropdownMenuGroup>
            <DropdownMenuItem onClick={() => onAction('add-child', dept)}>
              <Plus />
              {t('crud.addChild')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        )}
        {canDelete && (
          <>
            {canCreate && <DropdownMenuSeparator />}
            <DropdownMenuGroup>
              <DropdownMenuItem variant="destructive" disabled={dept.isSystem} onClick={() => onAction('delete', dept)}>
                <Trash2 />
                {dept.isSystem ? t('dept.builtIn') : t('crud.delete')}
              </DropdownMenuItem>
            </DropdownMenuGroup>
          </>
        )}
      </RowActionsMenu>
    </div>
  )
}

export function createDeptColumns(
  onAction: (action: DeptAction, dept: DeptResp) => void,
  t: Translator
): ColumnDef<DataTableFeatures, DeptResp>[] {
  return [
    {
      accessorKey: 'name',
      header: t('dept.name'),
      enableHiding: false,
      cell: ({ row }) => {
        const dept = row.original
        const canExpand = row.getCanExpand()
        const isExpanded = row.getIsExpanded()
        const depth = row.depth

        return (
          <div className="flex items-center gap-2" style={{ paddingLeft: `${depth * 24}px` }}>
            {canExpand ? (
              <button
                type="button"
                aria-label={isExpanded ? t('crud.collapse') : t('crud.expand')}
                onClick={e => {
                  e.stopPropagation()
                  row.toggleExpanded()
                }}
                className="flex size-5 shrink-0 items-center justify-center rounded-xs text-muted-foreground transition-colors hover:bg-muted hover:text-foreground"
              >
                <ChevronRight
                  className={cn('size-4 transition-transform duration-200', isExpanded && 'rotate-90 text-foreground')}
                />
              </button>
            ) : (
              <span className="size-5 shrink-0" />
            )}

            <Building2 className="size-4 shrink-0 text-muted-foreground" />

            <span className={cn('truncate text-sm', depth === 0 ? 'font-medium text-foreground' : 'text-foreground')}>
              {dept.name}
            </span>
          </div>
        )
      }
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) =>
        row.original.navigationOnly ? <span>{EMPTY_PLACEHOLDER}</span> : <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'sort',
      header: t('crud.sort'),
      cell: ({ row }) => <span>{row.original.navigationOnly ? EMPTY_PLACEHOLDER : row.original.sort}</span>
    },
    {
      accessorKey: 'isSystem',
      header: t('crud.systemBuiltIn'),
      cell: ({ row }) =>
        row.original.navigationOnly ? (
          <span>{EMPTY_PLACEHOLDER}</span>
        ) : (
          <FlagBadge active={row.original.isSystem} activeLabel={t('crud.builtIn')} inactiveLabel={t('crud.custom')} />
        )
    },
    textColumn('description', t('crud.description')),
    textColumn('createUserString', t('crud.createdBy')),
    textColumn('createTime', t('crud.createdAt')),
    textColumn('updateUserString', t('crud.updatedBy')),
    textColumn('updateTime', t('crud.updatedAt')),
    {
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions dept={row.original} onAction={onAction} />
    }
  ]
}
