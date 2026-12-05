import * as React from 'react'

import { UserPlus } from 'lucide-react'

import { useI18n } from '@/lib/i18n'
import { UserPicker } from '@/components/user-picker'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'

interface NoticeUserPickerProps {
  readonly open: boolean
  readonly selected: string[]
  readonly onClose: () => void
  readonly onConfirm: (ids: string[]) => void
}

/** The Vue page uses a user-selection modal; this is the same picker in the project's dialog style. */
export function NoticeUserPicker({ open, selected, onClose, onConfirm }: NoticeUserPickerProps) {
  const { t } = useI18n()
  const [selectedIds, setSelectedIds] = React.useState<Set<string>>(new Set())

  React.useEffect(() => {
    if (open) {
      setSelectedIds(new Set(selected))
    }
  }, [open, selected])

  const toggleSelect = (id: string) => {
    setSelectedIds(prev => {
      const next = new Set(prev)
      if (next.has(id)) {
        next.delete(id)
      } else {
        next.add(id)
      }
      return next
    })
  }

  return (
    <Dialog
      open={open}
      onOpenChange={next => {
        if (!next) {
          onClose()
        }
      }}
    >
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <div className="flex items-center gap-2">
            <UserPlus className="size-4" />
            <DialogTitle>{t('notice.chooseRecipients')}</DialogTitle>
          </div>
          <DialogDescription>{t('notice.chooseRecipientsHint')}</DialogDescription>
        </DialogHeader>

        <div className="flex flex-col gap-3">
          <UserPicker open={open} selectedIds={selectedIds} onToggle={toggleSelect} />

          <div className="flex items-center justify-between px-1 text-xs text-muted-foreground">
            <span>{t('notice.selectedCount', { count: selectedIds.size })}</span>
            {selectedIds.size > 0 ? (
              <Button type="button" variant="ghost" size="xs" onClick={() => setSelectedIds(new Set())}>
                {t('crud.clear')}
              </Button>
            ) : null}
          </div>
        </div>

        <DialogFooter>
          <Button type="button" variant="outline" onClick={onClose}>
            {t('crud.cancel')}
          </Button>
          <Button type="button" onClick={() => onConfirm(Array.from(selectedIds))}>
            {t('crud.confirm')}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
