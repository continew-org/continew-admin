import type { ReactNode } from 'react'

import { cn } from 'cn'
import { Bar, BarChart, CartesianGrid, Cell, Pie, PieChart, XAxis, YAxis } from 'recharts'

import { QueryState } from '@/components/query-state'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { type ChartConfig, ChartContainer, ChartTooltip, ChartTooltipContent } from '@/components/ui/chart'
import { Skeleton } from '@/components/ui/skeleton'
import { useI18n } from '@/lib/i18n'
import type { Translator } from '@/lib/i18n/messages'
import type { DashboardChartItem } from '@/lib/api/dashboard'

import { dashboardChartColor } from '../../-chart-color'

function getValueConfig(t: Translator) {
  return {
    value: {
      label: t('analysis.views'),
      color: 'var(--chart-1)'
    }
  } satisfies ChartConfig
}

interface ChartCardProps {
  readonly title: string
  readonly description: string
  readonly isPending: boolean
  readonly isError: boolean
  readonly isEmpty: boolean
  readonly onRetry: () => void
  readonly children: ReactNode
  readonly className?: string
}

export function ChartCard({
  title,
  description,
  isPending,
  isError,
  isEmpty,
  onRetry,
  children,
  className
}: ChartCardProps) {
  const { t } = useI18n()
  return (
    <Card className={className}>
      <CardHeader>
        <CardTitle>
          <h2>{title}</h2>
        </CardTitle>
        <CardDescription>{description}</CardDescription>
      </CardHeader>
      <CardContent>
        {isPending ? (
          <Skeleton className="h-60 w-full" />
        ) : isError ? (
          <QueryState state="error" className="h-60" onRetry={onRetry} />
        ) : isEmpty ? (
          <QueryState state="empty" className="h-60" title={t('shell.noData')} />
        ) : (
          children
        )}
      </CardContent>
    </Card>
  )
}

interface RankBarChartProps {
  readonly data: DashboardChartItem[]
  readonly vertical?: boolean
  readonly className?: string
}

export function RankBarChart({ data, vertical = false, className }: RankBarChartProps) {
  const { t } = useI18n()
  const radius: [number, number, number, number] = vertical ? [0, 4, 4, 0] : [4, 4, 0, 0]

  return (
    <ChartContainer config={getValueConfig(t)} debounce={220} className={cn('aspect-auto h-60 w-full', className)}>
      <BarChart
        accessibilityLayer
        data={data}
        layout={vertical ? 'vertical' : 'horizontal'}
        margin={{ left: 4, right: 12, top: 8, bottom: 0 }}
      >
        <CartesianGrid horizontal={!vertical} vertical={vertical} strokeOpacity={0.5} />
        {vertical ? (
          <>
            <XAxis type="number" hide />
            <YAxis
              type="category"
              dataKey="name"
              width="auto"
              tickLine={false}
              axisLine={false}
              tickMargin={4}
              tickFormatter={(name: string) => (name.length > 8 ? `${name.slice(0, 8)}…` : name)}
            />
          </>
        ) : (
          <>
            <XAxis dataKey="name" tickLine={false} axisLine={false} tickMargin={8} />
            <YAxis type="number" hide />
          </>
        )}
        <ChartTooltip
          cursor={false}
          position={vertical ? { x: 0 } : undefined}
          wrapperStyle={{ maxWidth: '100%' }}
          content={({ active, payload, label }) => (
            <div role="status">
              <ChartTooltipContent
                active={active}
                payload={payload}
                label={label}
                indicator="line"
                className="min-w-0 wrap-anywhere"
              />
            </div>
          )}
        />
        <Bar dataKey="value" fill="var(--color-value)" radius={radius} barSize={vertical ? 14 : 28} />
      </BarChart>
    </ChartContainer>
  )
}

export function DistributionPieChart({ data, className }: { data: DashboardChartItem[]; className?: string }) {
  const { t } = useI18n()
  // The backend adds a synthetic "其他" bucket; translate it here so a language switch updates it immediately.
  const displayData = data.map(item => ({
    ...item,
    name: item.name === '其他' || item.name === 'Other' ? t('analysis.other') : item.name
  }))
  return (
    <div className={cn('flex flex-col', className)}>
      <ChartContainer config={getValueConfig(t)} debounce={220} className="aspect-auto h-48 w-full">
        <PieChart>
          <ChartTooltip content={<ChartTooltipContent nameKey="name" />} />
          <Pie data={displayData} dataKey="value" nameKey="name" innerRadius={48} outerRadius={80} paddingAngle={2}>
            {displayData.map((item, index) => (
              <Cell key={item.name} fill={dashboardChartColor(index)} />
            ))}
          </Pie>
        </PieChart>
      </ChartContainer>
      <div className="mt-2 flex flex-wrap justify-center gap-x-3 gap-y-1">
        {displayData.map((item, index) => (
          <div key={item.name} className="flex items-center gap-1.5 text-xs text-muted-foreground">
            <span className="size-2 shrink-0 rounded-[2px]" style={{ backgroundColor: dashboardChartColor(index) }} />
            <span className="max-w-24 truncate">{item.name}</span>
          </div>
        ))}
      </div>
    </div>
  )
}
