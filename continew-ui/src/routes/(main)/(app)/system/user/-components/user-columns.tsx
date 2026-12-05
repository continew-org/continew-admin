import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { ColumnDef } from '@tanstack/react-table'
import { Eye, KeyRound, Pen, ShieldCheck, Trash2 } from 'lucide-react'

import { FlagBadge, TagList } from '@/components/data-badge'
import { RowActionsMenu } from '@/components/row-actions-menu'
import { StatusCell } from '@/components/status-cell'
import { TextCell } from '@/components/text-cell'
import { Avatar, AvatarFallback, AvatarImage } from '@/components/ui/avatar'
import { Button } from '@/components/ui/button'
import { DropdownMenuGroup, DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import type { UserResp } from '@/lib/api/user'
import type { DataTableFeatures } from '@/lib/data-table-features'
import { hasPermission } from '@/lib/permission'
import { getInitials } from '@/lib/utils'

import { genderLabel } from './user-display'

export type UserAction = 'detail' | 'edit' | 'resetPassword' | 'assignRoles' | 'delete'

type TextColumnKey =
  | 'deptName'
  | 'phone'
  | 'email'
  | 'description'
  | 'createUserString'
  | 'createTime'
  | 'updateUserString'
  | 'updateTime'

function textColumn(key: TextColumnKey, header: string): ColumnDef<DataTableFeatures, UserResp> {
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

function NicknameCell({ user }: { user: UserResp }) {
  const name = user.nickname || user.username

  return (
    <div className="flex items-center gap-2">
      <Avatar>
        <AvatarImage src={user.avatar ?? undefined} />
        <AvatarFallback>{getInitials(name)}</AvatarFallback>
      </Avatar>
      <span className="max-w-56 min-w-0 truncate" title={name}>
        {name}
      </span>
    </div>
  )
}

function RowActions({
  user,
  onAction,
  permissions
}: {
  user: UserResp
  onAction: (action: UserAction, user: UserResp) => void
  permissions: readonly string[]
}) {
  const { t } = useI18n()
  const isLocked = Boolean(user.disabled)
  const canUpdate = hasPermission(permissions, 'system:user:update')
  const canResetPassword = hasPermission(permissions, 'system:user:resetPwd')
  const canAssignRoles = hasPermission(permissions, 'system:user:updateRole')
  const canDelete = hasPermission(permissions, 'system:user:delete')
  const hasSecondaryActions = canUpdate || canResetPassword || canAssignRoles || canDelete

  return (
    <RowActionsMenu
      showMenu={hasSecondaryActions}
      primary={
        <Button
          variant="ghost"
          size="icon-sm"
          aria-label={t('user.details')}
          title={t('user.details')}
          onClick={() => onAction('detail', user)}
        >
          <Eye />
        </Button>
      }
    >
      {canUpdate && (
        <DropdownMenuGroup>
          <DropdownMenuItem disabled={isLocked} onClick={() => onAction('edit', user)}>
            <Pen />
            {t('user.edit')}
          </DropdownMenuItem>
        </DropdownMenuGroup>
      )}
      {(canResetPassword || canAssignRoles) && (
        <>
          <DropdownMenuSeparator />
          <DropdownMenuGroup>
            {canResetPassword && (
              <DropdownMenuItem disabled={isLocked} onClick={() => onAction('resetPassword', user)}>
                <KeyRound />
                {t('user.resetPassword')}
              </DropdownMenuItem>
            )}
            {canAssignRoles && (
              <DropdownMenuItem disabled={isLocked} onClick={() => onAction('assignRoles', user)}>
                <ShieldCheck />
                {t('user.assignRoles')}
              </DropdownMenuItem>
            )}
          </DropdownMenuGroup>
        </>
      )}
      {canDelete && (
        <>
          <DropdownMenuSeparator />
          <DropdownMenuItem variant="destructive" disabled={isLocked} onClick={() => onAction('delete', user)}>
            <Trash2 />
            {t('crud.delete')}
          </DropdownMenuItem>
        </>
      )}
    </RowActionsMenu>
  )
}

export function createUserColumns(
  onAction: (action: UserAction, user: UserResp) => void,
  rowOffset: number,
  permissions: readonly string[],
  t: Translator
) {
  const columns: ColumnDef<DataTableFeatures, UserResp>[] = [
    {
      id: 'index',
      header: t('crud.index'),
      enableHiding: false,
      cell: ({ row }) => <div className="tabular-nums">{rowOffset + row.index + 1}</div>
    },
    {
      accessorKey: 'nickname',
      header: t('profile.nickname'),
      cell: ({ row }) => <NicknameCell user={row.original} />
    },
    {
      accessorKey: 'username',
      header: t('login.username'),
      cell: ({ row }) => row.original.username
    },
    {
      accessorKey: 'status',
      header: t('crud.status'),
      cell: ({ row }) => <StatusCell status={row.original.status} />
    },
    {
      accessorKey: 'gender',
      header: t('profile.gender'),
      cell: ({ row }) => genderLabel(row.original.gender, t)
    },
    textColumn('deptName', t('user.department')),
    {
      accessorKey: 'roleNames',
      header: t('user.roles'),
      cell: ({ row }) => <TagList items={row.original.roleNames} max={1} />
    },
    textColumn('phone', t('user.mobile')),
    textColumn('email', t('user.email')),
    {
      accessorKey: 'isSystem',
      header: t('crud.systemBuiltIn'),
      cell: ({ row }) => (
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
      header: t('crud.actions'),
      enableHiding: false,
      cell: ({ row }) => <RowActions user={row.original} onAction={onAction} permissions={permissions} />
    }
  ]

  return columns
}
