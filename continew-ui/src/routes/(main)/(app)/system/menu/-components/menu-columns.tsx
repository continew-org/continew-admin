import type { ColumnDef } from '@tanstack/react-table'

import { ChevronRight, Database, ExternalLink, EyeOff, Folder, PenLine, Plus, Trash2 } from 'lucide-react'

import { BooleanCell, TypeBadge, type TypeTone } from '@/components/data-badge'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { Badge } from '@/components/ui/badge'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import { usePermission } from '@/hooks/use-permission'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import { MENU_TYPE_KEYS, type MenuResp, type MenuType } from '@/lib/api/menu'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { resolveMenuIcon } from '@/navigation/menu-icons'
import { cn } from 'cn'

export type MenuAction = 'edit' | 'add-child' | 'delete'

const MENU_TYPE_TONES: Record<MenuType, TypeTone> = {
  1: 'blue',
  2: 'teal',
  3: 'violet'
}

function MenuTypeBadge({ type }: { type: MenuType }) {
  const { t } = useI18n()
  return <TypeBadge tone={MENU_TYPE_TONES[type]} label={t(MENU_TYPE_KEYS[type])} />
}

type TextColumnKey = 'path' | 'name' | 'component'

function textColumn(key: TextColumnKey, header: string): ColumnDef<DataTableFeatures, MenuResp> {
  return {
    accessorKey: key,
    header,
    cell: ({ row }) => <span>{row.original[key] || EMPTY_PLACEHOLDER}</span>
  }
}

function RowActions({ menu, onAction }: { menu: MenuResp; onAction: (action: MenuAction, menu: MenuResp) => void }) {
  const { t } = useI18n()
  const { hasPermission } = usePermission()
  const canAddChild = menu.type === 1 || menu.type === 2

  return (
    <div className="flex items-center justify-center">
      <RowActionsMenu>
        <DropdownMenuGroup>
          {hasPermission('system:menu:update') && (
            <DropdownMenuItem onClick={() => onAction('edit', menu)}>
              <PenLine />
              {t('menu.edit')}
            </DropdownMenuItem>
          )}
          {hasPermission('system:menu:create') && canAddChild && (
            <DropdownMenuItem onClick={() => onAction('add-child', menu)}>
              <Plus />
              {t('crud.addChild')}
            </DropdownMenuItem>
          )}
        </DropdownMenuGroup>
        {hasPermission('system:menu:delete') && (
          <>
            <DropdownMenuSeparator />
            <DropdownMenuGroup>
              <DropdownMenuItem variant="destructive" onClick={() => onAction('delete', menu)}>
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

export function createMenuColumns(
  onAction: (action: MenuAction, menu: MenuResp) => void,
  t: Translator
): ColumnDef<DataTableFeatures, MenuResp>[] {
  return [
    {
      accessorKey: 'title',
      header: t('menu.name'),
      enableHiding: false,
      cell: ({ row }) => {
        const menu = row.original
        const canExpand = row.getCanExpand()
        const isExpanded = row.getIsExpanded()
        const depth = row.depth
        const Icon = menu.icon ? resolveMenuIcon(menu.icon) : Folder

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

            {menu.type !== 3 && <Icon className="size-4 shrink-0 text-muted-foreground" />}

            <span
              className={cn(
                'truncate text-sm',
                menu.type === 1 && 'font-medium text-foreground',
                menu.type === 2 && 'text-foreground',
                menu.type === 3 && 'text-muted-foreground'
              )}
            >
              {menu.title}
            </span>
          </div>
        )
      }
    },
    {
      accessorKey: 'titleEn',
      header: t('menu.englishTitle'),
      cell: ({ row }) => <span>{row.original.titleEn || EMPTY_PLACEHOLDER}</span>
    },
    {
      accessorKey: 'type',
      header: t('crud.type'),
      cell: ({ row }) => <MenuTypeBadge type={row.original.type} />
    },
    textColumn('path', t('menu.path')),
    textColumn('name', t('menu.componentName')),
    textColumn('component', t('menu.componentPath')),
    {
      accessorKey: 'permission',
      header: t('menu.permission'),
      cell: ({ row }) =>
        row.original.permission ? (
          <Badge variant="secondary">{row.original.permission}</Badge>
        ) : (
          <span>{EMPTY_PLACEHOLDER}</span>
        )
    },
    {
      accessorKey: 'sort',
      header: t('crud.sort'),
      cell: ({ row }) => <span>{row.original.sort}</span>
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'isHidden',
      header: t('menu.hidden'),
      cell: ({ row }) => <BooleanCell active={row.original.isHidden} label={t('menu.hidden')} icon={<EyeOff />} />
    },
    {
      accessorKey: 'isExternal',
      header: t('menu.external'),
      cell: ({ row }) => (
        <BooleanCell active={row.original.isExternal} label={t('menu.external')} icon={<ExternalLink />} />
      )
    },
    {
      accessorKey: 'isCache',
      header: t('menu.cache'),
      cell: ({ row }) => <BooleanCell active={row.original.isCache} label={t('menu.cache')} icon={<Database />} />
    },
    {
      id: 'actions',
      header: () => <div className="text-center">{t('crud.actions')}</div>,
      enableHiding: false,
      cell: ({ row }) => <RowActions menu={row.original} onAction={onAction} />
    }
  ]
}
