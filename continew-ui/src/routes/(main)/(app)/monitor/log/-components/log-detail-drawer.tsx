import { skipToken, useQuery } from '@tanstack/react-query'
import { cn } from 'cn'
import { ScrollText } from 'lucide-react'

import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { JsonViewer, type JsonValue } from '@/components/json-viewer/json-viewer'
import { QueryState } from '@/components/query-state'
import { Skeleton } from '@/components/ui/skeleton'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { getLog, logKeys } from '@/lib/api/log'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'
import { DETAIL_STALE_TIME_MS } from '@/lib/query-client'

import { LogStatusCell, TimeTakenCell } from './log-display'

const RAW_PAYLOAD_CLASS = cn(
  'max-h-72 overflow-auto overscroll-contain rounded-lg border bg-muted/40 p-3',
  'text-xs leading-relaxed break-all whitespace-pre-wrap'
)

type ParsedPayload =
  | { readonly kind: 'json'; readonly data: JsonValue }
  | { readonly kind: 'text'; readonly text: string }

/** A captured payload; a body that is not JSON stays readable as plain text. */
function parsePayload(raw: string | null): ParsedPayload | null {
  if (!raw) {
    return null
  }

  try {
    return { kind: 'json', data: JSON.parse(raw) as JsonValue }
  } catch {
    return { kind: 'text', text: raw }
  }
}

function Payload({ value, statusCode }: { value: string | null; statusCode?: number | null }) {
  const { t } = useI18n()
  const payload = parsePayload(value)

  if (!payload) {
    return <span className="text-sm text-muted-foreground">{t('crud.none')}</span>
  }

  if (payload.kind === 'text') {
    return <pre className={RAW_PAYLOAD_CLASS}>{payload.text}</pre>
  }

  return <JsonViewer data={payload.data} statusCode={statusCode} />
}

function PayloadTabs({
  headers,
  body,
  headersLabel,
  bodyLabel,
  statusCode
}: {
  headers: string | null
  body: string | null
  headersLabel: string
  bodyLabel: string
  statusCode?: number | null
}) {
  return (
    <Tabs defaultValue="headers">
      <TabsList>
        <TabsTrigger value="headers">{headersLabel}</TabsTrigger>
        <TabsTrigger value="body">{bodyLabel}</TabsTrigger>
      </TabsList>
      <TabsContent value="headers" className="pt-2">
        <Payload value={headers} statusCode={statusCode} />
      </TabsContent>
      <TabsContent value="body" className="pt-2">
        <Payload value={body} statusCode={statusCode} />
      </TabsContent>
    </Tabs>
  )
}

function LogDetailSkeleton() {
  return (
    <div className="flex flex-col gap-4">
      <Skeleton className="h-4 w-20" />
      <div className="grid grid-cols-1 gap-x-6 gap-y-4 sm:grid-cols-2">
        {Array.from({ length: 10 }, (_, index) => (
          <div key={index} className="flex flex-col gap-1">
            <Skeleton className="h-3 w-14" />
            <Skeleton className="h-5 w-32" />
          </div>
        ))}
      </div>
      <Skeleton className="h-4 w-20" />
      <Skeleton className="h-24 w-full" />
    </div>
  )
}

function TextDetail({ label, value, className }: { label: string; value: string | null; className?: string }) {
  return (
    <DetailField label={label} className={className}>
      {value || EMPTY_PLACEHOLDER}
    </DetailField>
  )
}

interface LogDetailDrawerProps {
  /** The log to show, or `null` before the first one is picked. */
  readonly logId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Read-only detail panel for one operation log. */
export function LogDetailDrawer({ logId, open, onClose }: LogDetailDrawerProps) {
  const { t } = useI18n()
  const query = useQuery({
    queryKey: logKeys.detail(logId),
    queryFn: logId === null ? skipToken : ({ signal }) => getLog(logId, signal),
    enabled: open,
    staleTime: DETAIL_STALE_TIME_MS,
    refetchOnMount: 'always'
  })
  const detail = query.data

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t('monitor.logDetails')}
      icon={<ScrollText className="size-4" />}
      width={40}
    >
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        {query.isPending ? (
          <LogDetailSkeleton />
        ) : query.isError || !detail ? (
          <QueryState state="error" onRetry={() => void query.refetch()} />
        ) : (
          <div className="flex flex-col gap-6">
            <section className="flex flex-col gap-3">
              <h3 className="text-sm font-medium text-foreground">{t('monitor.basicInfo')}</h3>
              <DetailGrid>
                <DetailField label={t('monitor.logId')}>
                  <span className="break-all">{detail.id}</span>
                </DetailField>
                <DetailField label="Trace ID">
                  <span className="break-all">{detail.traceId || EMPTY_PLACEHOLDER}</span>
                </DetailField>
                <TextDetail label={t('monitor.operator')} value={detail.createUserString} />
                <TextDetail label={t('monitor.operationTime')} value={formatLocalDateTime(detail.createTime)} />
                <TextDetail label={t('monitor.operation')} value={detail.description} />
                <TextDetail label={t('monitor.module')} value={detail.module} />
                <TextDetail label={t('monitor.operationIp')} value={detail.ip} />
                <TextDetail label={t('monitor.location')} value={detail.address} />
                <TextDetail label={t('monitor.browser')} value={detail.browser} />
                <TextDetail label={t('monitor.os')} value={detail.os} />
                <DetailField label={t('crud.status')}>
                  <LogStatusCell status={detail.status} errorMsg={detail.errorMsg} />
                </DetailField>
                <DetailField label={t('monitor.duration')}>
                  <TimeTakenCell timeTaken={detail.timeTaken} />
                </DetailField>
                <DetailField label={t('monitor.uri')} className="sm:col-span-2">
                  <span className="break-all">{detail.requestUrl || EMPTY_PLACEHOLDER}</span>
                </DetailField>
              </DetailGrid>
            </section>

            <section className="flex flex-col gap-3">
              <h3 className="text-sm font-medium text-foreground">{t('monitor.response')}</h3>
              <PayloadTabs
                headers={detail.responseHeaders}
                body={detail.responseBody}
                headersLabel={t('monitor.responseHeaders')}
                bodyLabel={t('monitor.responseBody')}
                statusCode={detail.statusCode}
              />
            </section>

            <section className="flex flex-col gap-3">
              <h3 className="text-sm font-medium text-foreground">{t('monitor.request')}</h3>
              <PayloadTabs
                headers={detail.requestHeaders}
                body={detail.requestBody}
                headersLabel={t('monitor.requestHeaders')}
                bodyLabel={t('monitor.requestBody')}
                statusCode={detail.statusCode}
              />
            </section>
          </div>
        )}
      </div>
    </EntityDrawer>
  )
}
