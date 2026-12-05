import { useQuery } from '@tanstack/react-query'

import { useI18n } from '@/lib/i18n'
import {
  dashboardKeys,
  getDashboardBrowser,
  getDashboardModule,
  getDashboardOs,
  getDashboardTimeslot
} from '@/lib/api/dashboard'

import { ChartCard, DistributionPieChart, RankBarChart } from './dashboard-charts'

export function DashboardTimeslot() {
  const { t } = useI18n()
  const query = useQuery({
    queryKey: dashboardKeys.timeslot(),
    queryFn: ({ signal }) => getDashboardTimeslot(signal)
  })

  const data = query.data ?? []

  return (
    <ChartCard
      title={t('analysis.timeslots')}
      className="xl:*:data-[slot=card-content]:mt-auto"
      description={t('analysis.timeslotDescription')}
      isPending={query.isPending}
      isError={query.isError}
      isEmpty={!data.some(item => item.value > 0)}
      onRetry={() => void query.refetch()}
    >
      <RankBarChart data={data} />
    </ChartCard>
  )
}

export function DashboardModule() {
  const { t } = useI18n()
  const query = useQuery({
    queryKey: dashboardKeys.module(),
    queryFn: ({ signal }) => getDashboardModule(signal)
  })

  const data = query.data ?? []

  return (
    <ChartCard
      title={t('analysis.topModules')}
      description={t('analysis.modulesDescription')}
      isPending={query.isPending}
      isError={query.isError}
      isEmpty={!data.some(item => item.value > 0)}
      onRetry={() => void query.refetch()}
    >
      <RankBarChart data={data} vertical />
    </ChartCard>
  )
}

export function DashboardOs() {
  const { t } = useI18n()
  const query = useQuery({
    queryKey: dashboardKeys.os(),
    queryFn: ({ signal }) => getDashboardOs(signal)
  })

  const data = query.data ?? []

  return (
    <ChartCard
      title={t('analysis.os')}
      description={t('analysis.osDescription')}
      isPending={query.isPending}
      isError={query.isError}
      isEmpty={!data.some(item => item.value > 0)}
      onRetry={() => void query.refetch()}
    >
      <DistributionPieChart data={data} />
    </ChartCard>
  )
}

export function DashboardBrowser() {
  const { t } = useI18n()
  const query = useQuery({
    queryKey: dashboardKeys.browser(),
    queryFn: ({ signal }) => getDashboardBrowser(signal)
  })

  const data = query.data ?? []

  return (
    <ChartCard
      title={t('analysis.browsers')}
      description={t('analysis.browsersDescription')}
      isPending={query.isPending}
      isError={query.isError}
      isEmpty={!data.some(item => item.value > 0)}
      onRetry={() => void query.refetch()}
    >
      <DistributionPieChart data={data} />
    </ChartCard>
  )
}
