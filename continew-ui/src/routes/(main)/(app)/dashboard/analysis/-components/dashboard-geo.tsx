import { useQuery } from '@tanstack/react-query'

import { useI18n } from '@/lib/i18n'
import { dashboardKeys, getDashboardGeo } from '@/lib/api/dashboard'

import { ChartCard, RankBarChart } from './dashboard-charts'

export function DashboardGeo() {
  const { t } = useI18n()
  const query = useQuery({
    queryKey: dashboardKeys.geo(),
    queryFn: ({ signal }) => getDashboardGeo(signal)
  })

  const data = [...(query.data ?? [])]
    .filter(item => item.value > 0)
    .sort((a, b) => b.value - a.value)
    .slice(0, 10)

  return (
    <ChartCard
      title={t('analysis.regions')}
      description={t('analysis.regionsDescription')}
      isPending={query.isPending}
      isError={query.isError}
      isEmpty={data.length === 0}
      onRetry={() => void query.refetch()}
    >
      <RankBarChart data={data} vertical />
    </ChartCard>
  )
}
