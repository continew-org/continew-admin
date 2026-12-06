import { Plus, Search, X } from 'lucide-react'

import { cn } from 'cn'

import { QueryState } from '@/components/query-state'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { InputGroup, InputGroupAddon, InputGroupButton, InputGroupInput } from '@/components/ui/input-group'
import { Skeleton } from '@/components/ui/skeleton'
import type { RoleResp } from '@/lib/api/role'
import { useI18n } from '@/lib/i18n'

import { BuiltInBadge, DataScopeBadge } from './role-badge'

interface RoleListPanelProps {
  readonly roles: readonly RoleResp[]
  readonly hasRawData: boolean
  readonly selectedId: string | number | null
  readonly keyword: string
  readonly onKeywordChange: (keyword: string) => void
  readonly isLoading: boolean
  readonly isError: boolean
  readonly onRetry: () => void
  readonly onSelect: (role: RoleResp) => void
  readonly canCreate: boolean
  readonly onCreate: () => void
}

export function RoleListPanel({
  roles,
  hasRawData,
  selectedId,
  keyword,
  onKeywordChange,
  isLoading,
  isError,
  onRetry,
  onSelect,
  canCreate,
  onCreate
}: RoleListPanelProps) {
  const { t } = useI18n()

  return (
    <Card className="flex min-h-0 flex-col gap-0 overflow-hidden py-0 lg:h-full">
      <div className="shrink-0 border-b p-3">
        <InputGroup className="h-8">
          <InputGroupAddon align="inline-start">
            <Search className="size-3.5" />
          </InputGroupAddon>
          <InputGroupInput
            aria-label={t('role.search')}
            placeholder={t('role.searchWorkbench')}
            value={keyword}
            onChange={event => onKeywordChange(event.target.value)}
            className="h-full text-sm max-[769px]:text-base!"
          />
          {keyword && (
            <InputGroupAddon align="inline-end">
              <InputGroupButton
                type="button"
                size="icon-xs"
                aria-label={t('crud.clearSearch')}
                onClick={() => onKeywordChange('')}
              >
                <X className="size-3.5" />
              </InputGroupButton>
            </InputGroupAddon>
          )}
        </InputGroup>
      </div>

      <div className="min-h-0 flex-1 overflow-y-auto p-2 max-lg:max-h-[320px]">
        {isLoading ? (
          <div className="flex flex-col gap-1.5 p-1">
            {Array.from({ length: 8 }, (_, index) => (
              <Skeleton key={index} className="h-14 w-full rounded-lg" />
            ))}
          </div>
        ) : isError ? (
          <QueryState state="error" className="py-10" onRetry={onRetry} />
        ) : roles.length === 0 ? (
          <div className="flex flex-col items-center justify-center gap-3 px-4 py-12 text-center">
            <p className="text-sm text-muted-foreground">
              {hasRawData ? t('role.noFilteredRoles') : t('role.noRoles')}
            </p>
            {hasRawData ? (
              <Button type="button" variant="outline" size="sm" onClick={() => onKeywordChange('')}>
                {t('crud.clearSearch')}
              </Button>
            ) : canCreate ? (
              <Button type="button" size="sm" onClick={onCreate}>
                <Plus />
                {t('role.create')}
              </Button>
            ) : null}
          </div>
        ) : (
          <div className="flex flex-col gap-1">
            {roles.map(role => {
              const isSelected = selectedId !== null && String(role.id) === String(selectedId)

              return (
                <button
                  key={role.id}
                  type="button"
                  aria-current={isSelected ? 'true' : undefined}
                  onClick={() => onSelect(role)}
                  className={cn(
                    'flex w-full flex-col gap-1.5 rounded-lg border px-3 py-2.5 text-left transition-colors',
                    isSelected
                      ? 'border-primary/40 bg-primary/5'
                      : 'border-transparent hover:bg-muted/60 focus-visible:bg-muted/60'
                  )}
                >
                  <div className="flex min-w-0 items-center justify-between gap-2">
                    <span className="flex min-w-0 items-center gap-1.5">
                      <span className="truncate text-sm font-medium">{role.name}</span>
                      {role.isSystem ? <BuiltInBadge /> : null}
                    </span>
                    <DataScopeBadge scope={role.dataScope} />
                  </div>
                  <span className="truncate text-xs text-muted-foreground">
                    {role.code}
                    {role.description ? ` · ${role.description}` : ''}
                  </span>
                </button>
              )
            })}
          </div>
        )}
      </div>
    </Card>
  )
}
