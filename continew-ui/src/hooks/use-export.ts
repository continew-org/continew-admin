import * as React from 'react'

import { toast } from '@/components/ui/toast'
import { t } from '@/lib/i18n/messages'

/** Runs a table export with a single in-flight state and the standard success toast. */
export function useExport<TParams>(exportFn: (params: TParams) => Promise<void>, successMessage?: string) {
  const [isExporting, setIsExporting] = React.useState(false)

  const exportData = async (params: TParams) => {
    setIsExporting(true)

    try {
      await exportFn(params)
      toast.add({ title: successMessage ?? t('crud.exportStarted'), type: 'success' })
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsExporting(false)
    }
  }

  return { isExporting, exportData }
}
