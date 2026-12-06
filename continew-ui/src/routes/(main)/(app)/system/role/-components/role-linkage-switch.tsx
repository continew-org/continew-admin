import { cn } from 'cn'

import { Switch } from '@/components/ui/switch'
import { useI18n } from '@/lib/i18n'

interface RoleLinkageSwitchProps {
  readonly checked: boolean
  readonly disabled?: boolean
  readonly onCheckedChange: (checked: boolean) => void
}

export function RoleLinkageSwitch({ checked, disabled = false, onCheckedChange }: RoleLinkageSwitchProps) {
  const { t } = useI18n()
  const label = t('role.cascade')

  return (
    <div className={cn('flex shrink-0 items-center gap-1.5 text-xs text-muted-foreground', disabled && 'opacity-60')}>
      <span className="cursor-help" title={checked ? t('role.linkageHintOn') : t('role.linkageHintOff')}>
        {label}
      </span>
      <Switch checked={checked} disabled={disabled} aria-label={label} onCheckedChange={onCheckedChange} />
    </div>
  )
}
