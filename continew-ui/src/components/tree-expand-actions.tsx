import type { MouseEvent } from 'react'
import { ChevronsDownUp, ChevronsUpDown } from 'lucide-react'

import { useI18n } from '@/lib/i18n'
import { Button } from '@/components/ui/button'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'

export interface TreeExpandActionsProps {
  readonly onExpandAll: (event: MouseEvent<HTMLButtonElement>) => void
  readonly onCollapseAll: (event: MouseEvent<HTMLButtonElement>) => void
}

/** The expand/collapse button pair shared by the tree shells. */
export function TreeExpandActions({ onExpandAll, onCollapseAll }: TreeExpandActionsProps) {
  const { t } = useI18n()
  return (
    <div className="flex shrink-0 items-center gap-0.5">
      <Tooltip>
        <TooltipTrigger
          render={
            <Button
              type="button"
              variant="ghost"
              size="icon-xs"
              aria-label={t('crud.expandAll')}
              onClick={onExpandAll}
            />
          }
        >
          <ChevronsUpDown className="size-3" />
        </TooltipTrigger>
        <TooltipContent side="top">{t('crud.expandAll')}</TooltipContent>
      </Tooltip>

      <Tooltip>
        <TooltipTrigger
          render={
            <Button
              type="button"
              variant="ghost"
              size="icon-xs"
              aria-label={t('crud.collapseAll')}
              onClick={onCollapseAll}
            />
          }
        >
          <ChevronsDownUp className="size-3" />
        </TooltipTrigger>
        <TooltipContent side="top">{t('crud.collapseAll')}</TooltipContent>
      </Tooltip>
    </div>
  )
}
