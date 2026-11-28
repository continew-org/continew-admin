import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { cn } from 'cn'
import { format } from 'date-fns'
import { CalendarDays } from 'lucide-react'
import type { DateRange } from 'react-day-picker'

import { Button } from '@/components/ui/button'
import { Calendar } from '@/components/ui/calendar'
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover'
import { useIsMobile } from '@/hooks/use-mobile'

interface DateRangeFilterProps {
  readonly value: DateRange | undefined
  readonly onChange: (value: DateRange | undefined) => void
  /** Shown while no range is picked. */
  readonly placeholder?: string
  /** Extra classes for the trigger, e.g. to span both columns of the mobile filter grid. */
  readonly className?: string
}

/**
 * A controlled day-range filter.
 *
 * Unlike `DateRangePicker`, it starts empty when the caller passes no value, so a screen
 * can decide whether a range applies by default.
 */
export function DateRangeFilter({ value, onChange, placeholder: placeholderProp, className }: DateRangeFilterProps) {
  const { t, locale } = useI18n()
  const placeholder = placeholderProp ?? t('date.choose')
  const [open, setOpen] = React.useState(false)
  const isMobile = useIsMobile()
  let label = placeholder

  if (value?.from) {
    const displayDate = (date: Date) =>
      locale === 'zh-CN' ? format(date, 'yyyy-MM-dd') : date.toLocaleDateString(locale)
    const from = displayDate(value.from)
    label = value.to ? `${from} - ${displayDate(value.to)}` : from
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger
        render={
          <Button
            variant="outline"
            className={cn(
              'max-w-full min-w-0 justify-start overflow-hidden border-control-border bg-transparent font-normal',
              className
            )}
          />
        }
      >
        <CalendarDays />
        <span className="min-w-0 truncate">{label}</span>
      </PopoverTrigger>
      <PopoverContent className="w-auto max-w-[calc(100vw-1rem)] overflow-hidden p-0" align="start">
        <Calendar
          mode="range"
          defaultMonth={value?.from}
          selected={value}
          onSelect={onChange}
          numberOfMonths={isMobile ? 1 : 2}
        />
      </PopoverContent>
    </Popover>
  )
}
