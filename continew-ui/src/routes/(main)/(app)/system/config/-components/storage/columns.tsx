import type { ReactNode } from 'react'

import { CircleCheck, CircleSlash, PenLine, Star, Trash2 } from 'lucide-react'

import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { StorageResp } from '@/lib/api/storage'

import { MonoCell, RecycleBinCell, StorageNameCell } from './display'

/** The row actions a storage row raises. */
export type StorageAction = 'edit' | 'setDefault' | 'toggleStatus' | 'delete'

/**
 * One column of a storage group table.
 *
 * The group panels render plain tables, the way the infrastructure screen does, so a column only
 * needs a header, a width for its `colgroup` entry, and a cell renderer.
 */
export interface StorageColumn {
  readonly id: string
  readonly header: string
  /** `colgroup` width; the tables use a fixed layout so long paths truncate instead of stretching. */
  readonly width: string
  readonly headerClassName?: string
  readonly cell: (storage: StorageResp) => ReactNode
}

export interface StorageColumnOptions {
  readonly onAction: (action: StorageAction, storage: StorageResp) => void
}

/** Sum of the local column widths, so the fixed layout keeps them instead of squeezing. */
export const LOCAL_TABLE_MIN_WIDTH = 'min-w-[1232px]'

/** Sum of the object-storage column widths. */
export const OSS_TABLE_MIN_WIDTH = 'min-w-[1616px]'

function getNameColumn(t: Translator): StorageColumn {
  return {
    id: 'name',
    header: t('crud.name'),
    width: 'w-64',
    cell: storage => <StorageNameCell storage={storage} />
  }
}

function getStatusColumn(t: Translator): StorageColumn {
  return {
    id: 'status',
    header: t('crud.status'),
    width: 'w-28',
    cell: storage => <StatusCell status={storage.status} />
  }
}

function getRecycleBinColumn(t: Translator): StorageColumn {
  return {
    id: 'recycleBin',
    header: t('file.recycleBin'),
    width: 'w-28',
    cell: storage => <RecycleBinCell enabled={storage.recycleBinEnabled} />
  }
}

function RowActions({
  storage,
  onAction
}: {
  storage: StorageResp
  onAction: (action: StorageAction, storage: StorageResp) => void
}) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  // The backend refuses to disable or delete the default storage, and only an enabled one can
  // become the default.
  const isDefault = Boolean(storage.isDefault)
  const isEnabled = storage.status === 1
  const canPromote = hasPermission('system:storage:setDefault') && !isDefault
  const canEdit = hasPermission('system:storage:update')
  const canToggleStatus = hasPermission('system:storage:updateStatus') && !isDefault
  const canRemove = hasPermission('system:storage:delete') && !isDefault

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu
        primary={
          canEdit ? (
            <Button
              variant="ghost"
              size="icon-sm"
              aria-label={t('crud.edit')}
              title={t('crud.edit')}
              onClick={() => onAction('edit', storage)}
            >
              <PenLine />
            </Button>
          ) : undefined
        }
        showMenu={canPromote || canToggleStatus || canRemove}
      >
        {canPromote && (
          <DropdownMenuGroup>
            <DropdownMenuItem disabled={!isEnabled} onClick={() => onAction('setDefault', storage)}>
              <Star />
              {t('crud.setDefault')}
            </DropdownMenuItem>
          </DropdownMenuGroup>
        )}

        {canToggleStatus && (
          <>
            {canPromote && <DropdownMenuSeparator />}
            <DropdownMenuGroup>
              <DropdownMenuItem onClick={() => onAction('toggleStatus', storage)}>
                {isEnabled ? <CircleSlash /> : <CircleCheck />}
                {isEnabled ? t('crud.disable') : t('crud.enable')}
              </DropdownMenuItem>
            </DropdownMenuGroup>
          </>
        )}

        {canRemove && (
          <>
            {(canPromote || canToggleStatus) && <DropdownMenuSeparator />}
            <DropdownMenuGroup>
              <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', storage)}>
                <Trash2 />
                {t('crud.delete')}
              </DropdownMenuItem>
            </DropdownMenuGroup>
          </>
        )}
      </RowActionsMenu>
    </div>
  )
}

function actionsColumn(onAction: (action: StorageAction, storage: StorageResp) => void, t: Translator): StorageColumn {
  return {
    id: 'actions',
    header: t('crud.actions'),
    width: 'w-28',
    headerClassName: 'text-center',
    cell: storage => <RowActions storage={storage} onAction={onAction} />
  }
}

/** 本地存储: the two paths the Vue client's `StorageLocal.vue` shows, plus the recycle bin. */
export function createLocalStorageColumns(options: StorageColumnOptions, t: Translator): StorageColumn[] {
  return [
    getNameColumn(t),
    getStatusColumn(t),
    {
      id: 'bucketName',
      header: t('storage.path'),
      width: 'w-80',
      cell: storage => <MonoCell value={storage.bucketName} />
    },
    {
      id: 'domain',
      header: t('storage.accessPath'),
      width: 'w-80',
      cell: storage => <MonoCell value={storage.domain} />
    },
    getRecycleBinColumn(t),
    actionsColumn(options.onAction, t)
  ]
}

/** 对象存储: the credentials and addresses the Vue client's `StorageOss.vue` shows. */
export function createOssStorageColumns(options: StorageColumnOptions, t: Translator): StorageColumn[] {
  return [
    getNameColumn(t),
    getStatusColumn(t),
    {
      id: 'accessKey',
      header: 'Access Key',
      width: 'w-56',
      cell: storage => <MonoCell value={storage.accessKey} />
    },
    {
      id: 'endpoint',
      header: 'Endpoint',
      width: 'w-72',
      cell: storage => <MonoCell value={storage.endpoint} />
    },
    {
      id: 'bucketName',
      header: 'Bucket',
      width: 'w-56',
      cell: storage => <MonoCell value={storage.bucketName} />
    },
    {
      id: 'domain',
      header: t('storage.customDomain'),
      width: 'w-72',
      cell: storage => <MonoCell value={storage.domain} />
    },
    getRecycleBinColumn(t),
    actionsColumn(options.onAction, t)
  ]
}
