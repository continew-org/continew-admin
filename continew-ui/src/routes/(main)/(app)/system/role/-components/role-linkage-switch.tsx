import { cn } from 'cn'

import { Switch } from '@/components/ui/switch'

interface RoleLinkageSwitchProps {
  readonly checked: boolean
  readonly disabled?: boolean
  readonly onCheckedChange: (checked: boolean) => void
}

export function RoleLinkageSwitch({ checked, disabled = false, onCheckedChange }: RoleLinkageSwitchProps) {
  return (
    <div className={cn('flex shrink-0 items-center gap-1.5 text-xs text-muted-foreground', disabled && 'opacity-60')}>
      <span className="cursor-help" title={checked ? '勾选上级时自动勾选全部下级' : '独立选择，勾选上级时不会联动下级'}>
        父子联动
      </span>
      <Switch checked={checked} disabled={disabled} aria-label="父子联动" onCheckedChange={onCheckedChange} />
    </div>
  )
}
