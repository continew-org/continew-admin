import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { ColumnDef, ColumnVisibilityState } from '@tanstack/react-table'

import { Eye, FileText, Pen, Trash2 } from 'lucide-react'

import { FlagBadge } from '@/components/data-badge'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { TextCell } from '@/components/text-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import type { NoticeResp } from '@/lib/api/notice'
import type { DataTableFeatures } from '@/lib/data-table-features'

import { NoticeMethodTags, NoticeStatusBadge, NoticeTypeBadge, noticeOptionLabel } from './notice-display'
import type { NoticeDicts } from './use-notice-dicts'

export type NoticeAction = 'detail' | 'view' | 'edit' | 'delete'

/** 置顶 is hidden by default, as it is in the Vue table. */
export const HIDDEN_BY_DEFAULT: ColumnVisibilityState = {
  isTop: false
}

/** Every code the row menu can show; the menu is dropped when the user has none of them. */
const ROW_ACTION_PERMISSIONS = [
  'system:notice:get',
  'system:notice:view',
  'system:notice:update',
  'system:notice:delete'
]

function yesNoColumn(
  key: 'isTiming' | 'isTop',
  header: string,
  t: Translator
): ColumnDef<DataTableFeatures, NoticeResp> {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => <FlagBadge active={row.original[key]} activeLabel={t('crud.yes')} inactiveLabel={t('crud.no')} />
  }
}

function RowActions({
  notice,
  onAction
}: {
  notice: NoticeResp
  onAction: (action: NoticeAction, notice: NoticeResp) => void
}) {
  const { t } = useI18n()
  const { hasPermission, hasAnyPermission } = usePermission()

  if (!hasAnyPermission(ROW_ACTION_PERMISSIONS)) {
    return null
  }

  const canDetail = hasPermission('system:notice:get')
  const canPreview = hasPermission('system:notice:view')
  const canEdit = hasPermission('system:notice:update')
  const canDelete = hasPermission('system:notice:delete')
  const canEditInMenu = canDetail && canEdit
  const hasGroup = canPreview || canEditInMenu

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        showMenu={hasGroup || canDelete}
        primary={
          canDetail ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('notice.details')}
              title={t('notice.details')}
              onClick={() => onAction('detail', notice)}
            >
              <Eye />
            </Button>
          ) : canEdit ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('notice.edit')}
              title={t('notice.edit')}
              onClick={() => onAction('edit', notice)}
            >
              <Pen />
            </Button>
          ) : undefined
        }
      >
        {hasGroup ? (
          <DropdownMenuGroup>
            {canPreview && (
              <DropdownMenuItem onClick={() => onAction('view', notice)}>
                <FileText />
                {t('notice.preview')}
              </DropdownMenuItem>
            )}
            {canEditInMenu && (
              <DropdownMenuItem onClick={() => onAction('edit', notice)}>
                <Pen />
                {t('notice.edit')}
              </DropdownMenuItem>
            )}
          </DropdownMenuGroup>
        ) : null}
        {hasGroup && canDelete ? <DropdownMenuSeparator /> : null}
        {canDelete ? (
          <DropdownMenuGroup>
            <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', notice)}>
              <Trash2 />
              {t('crud.delete')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        ) : null}
      </RowActionsMenu>
    </div>
  )
}

/** Builds the notice table columns, matching the Vue order and the user table conventions. */
export function createNoticeColumns(
  dicts: NoticeDicts,
  onAction: (action: NoticeAction, notice: NoticeResp) => void,
  rowOffset: number,
  t: Translator
): ColumnDef<DataTableFeatures, NoticeResp>[] {
  return [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div>{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'title',
      header: t('notice.title'),
      cell: ({ row }) => <TextCell value={row.original.title} className="max-w-72 font-medium" />
    },
    {
      accessorKey: 'createUserString',
      header: t('notice.publisher'),
      cell: ({ row }) => <TextCell value={row.original.createUserString} />
    },
    {
      accessorKey: 'noticeScope',
      header: t('notice.scope'),
      cell: ({ row }) => <div>{noticeOptionLabel(dicts.scopeOptions, row.original.noticeScope)}</div>
    },
    {
      accessorKey: 'noticeMethods',
      header: t('notice.methods'),
      cell: ({ row }) => <NoticeMethodTags methods={row.original.noticeMethods} options={dicts.methodOptions} />
    },
    {
      accessorKey: 'type',
      header: t('notice.category'),
      cell: ({ row }) => <NoticeTypeBadge type={row.original.type} options={dicts.typeOptions} />
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <NoticeStatusBadge status={row.original.status} options={dicts.statusOptions} />
    },
    yesNoColumn('isTiming', t('notice.scheduled'), t),
    {
      accessorKey: 'publishTime',
      header: t('notice.publishTime'),
      cell: ({ row }) => <TextCell value={formatLocalDateTime(row.original.publishTime)} />
    },
    yesNoColumn('isTop', t('notice.isPinned'), t),
    {
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions notice={row.original} onAction={onAction} />
    }
  ]
}
