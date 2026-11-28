import { t as translateNow } from '@/lib/i18n/messages'
import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { useQueryClient } from '@tanstack/react-query'

import { Download, FileSpreadsheet, RotateCcw, Upload } from 'lucide-react'

import { cn } from 'cn'

import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { EntityDrawer } from '@/components/entity-drawer'
import {
  downloadUserImportTemplate,
  importUsers,
  parseUserImport,
  userKeys,
  type UserImportParseResp,
  type UserImportPolicy,
  type UserStatus
} from '@/lib/api/user'
import { reportError } from '@/lib/http'

import type { LabelKey } from '@/lib/i18n/messages'

const POLICY_OPTIONS: { value: UserImportPolicy; labelKey: LabelKey }[] = [
  { value: 1, labelKey: 'user.skipRow' },
  { value: 2, labelKey: 'user.updateRow' },
  { value: 3, labelKey: 'user.stopImport' }
]

const STATUS_OPTIONS: { value: UserStatus; labelKey: LabelKey }[] = [
  { value: 1, labelKey: 'crud.enabled' },
  { value: 2, labelKey: 'crud.disabled' }
]

/** Import expiry has no distinct API code; either server locale can request a fresh upload. */
function isImportExpired(error: unknown) {
  return (
    error instanceof Error &&
    (error.message.includes('过期') ||
      error.message.includes('重新上传') ||
      error.message === 'The import has expired. Upload the file again.')
  )
}

function Stat({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-md border px-2 py-1.5">
      <div className="text-xs text-muted-foreground">{label}</div>
      <div className="text-base font-semibold tabular-nums">{value}</div>
    </div>
  )
}

function PolicySelect({
  label,
  value,
  onChange,
  disabled
}: {
  label: string
  value: UserImportPolicy
  onChange: (value: UserImportPolicy) => void
  disabled: boolean
}) {
  const { t } = useI18n()
  const items = POLICY_OPTIONS.map(option => ({ value: String(option.value), label: t(option.labelKey) }))
  return (
    <div className="flex items-center justify-between gap-3">
      <span className="text-sm text-muted-foreground">{label}</span>
      <Select items={items} value={String(value)} onValueChange={next => onChange(Number(next) as UserImportPolicy)}>
        <SelectTrigger aria-label={label} size="sm" className="w-32" disabled={disabled}>
          <SelectValue />
        </SelectTrigger>
        <SelectContent side="top">
          <SelectGroup>
            {items.map(option => (
              <SelectItem key={option.value} value={String(option.value)}>
                {option.label}
              </SelectItem>
            ))}
          </SelectGroup>
        </SelectContent>
      </Select>
    </div>
  )
}

interface UserImportDrawerProps {
  readonly open: boolean
  readonly onClose: () => void
}

/** User import: download the template, upload to parse (drag or click), then commit with policies. */
export function UserImportDrawer({ open, onClose }: UserImportDrawerProps) {
  const { t } = useI18n()
  const statuses = STATUS_OPTIONS.map(option => ({ value: String(option.value), label: t(option.labelKey) }))
  const queryClient = useQueryClient()
  const fileInputRef = React.useRef<HTMLInputElement>(null)

  const [file, setFile] = React.useState<File | null>(null)
  const [isDragging, setIsDragging] = React.useState(false)
  const [parsing, setParsing] = React.useState(false)
  const [parseResult, setParseResult] = React.useState<UserImportParseResp | null>(null)
  const [duplicateUser, setDuplicateUser] = React.useState<UserImportPolicy>(1)
  const [duplicateEmail, setDuplicateEmail] = React.useState<UserImportPolicy>(1)
  const [duplicatePhone, setDuplicatePhone] = React.useState<UserImportPolicy>(1)
  const [defaultStatus, setDefaultStatus] = React.useState<UserStatus>(1)
  const [importing, setImporting] = React.useState(false)

  // Reset the wizard every time the drawer opens so a previous import never leaks in.
  React.useEffect(() => {
    if (!open) return
    setFile(null)
    setIsDragging(false)
    setParsing(false)
    setParseResult(null)
    setDuplicateUser(1)
    setDuplicateEmail(1)
    setDuplicatePhone(1)
    setDefaultStatus(1)
    setImporting(false)
  }, [open])

  const resetUpload = () => {
    setFile(null)
    setParseResult(null)
    if (fileInputRef.current) fileInputRef.current.value = ''
  }

  const handleDownloadTemplate = async () => {
    try {
      await downloadUserImportTemplate()
    } catch (error) {
      reportError(error, translateNow('user.templateError'))
    }
  }

  const handleFile = async (nextFile: File) => {
    const name = nextFile.name.toLowerCase()
    if (!name.endsWith('.xlsx') && !name.endsWith('.xls')) {
      toast.add({ title: translateNow('user.chooseExcel'), type: 'error' })
      return
    }

    setFile(nextFile)
    setParseResult(null)
    setParsing(true)
    try {
      const parsed = await parseUserImport(nextFile)
      setParseResult(parsed)
    } catch {
      // The HTTP layer already reports the failure; let the user pick another file.
      setFile(null)
      if (fileInputRef.current) fileInputRef.current.value = ''
    } finally {
      setParsing(false)
    }
  }

  const handleImport = async () => {
    if (!parseResult) return
    setImporting(true)
    try {
      const imported = await importUsers({
        importKey: parseResult.importKey,
        duplicateUser,
        duplicateEmail,
        duplicatePhone,
        defaultStatus
      })
      toast.add({
        title: translateNow('user.importFinished', { created: imported.insertRows, updated: imported.updateRows }),
        type: 'success'
      })
      await queryClient.invalidateQueries({ queryKey: userKeys.lists() })
      onClose()
    } catch (error) {
      reportError(error, translateNow('user.importError'))
      // An expired import session cannot be retried with the same key, so send the user back
      // to the upload step instead of leaving an invalid "开始导入" button.
      if (isImportExpired(error)) {
        resetUpload()
      }
    } finally {
      setImporting(false)
    }
  }

  const busy = parsing || importing

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t('user.import')}
      icon={<Upload className="size-4" />}
      width={36}
      closeDisabled={busy}
      canClose={() => !busy}
    >
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        <div className="flex flex-col gap-4">
          <div className="flex flex-col gap-3 rounded-lg border bg-muted/30 p-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex flex-col gap-1">
              <span className="text-sm font-medium">{t('user.importTemplate')}</span>
              <span className="text-xs text-muted-foreground">{t('user.importHint')}</span>
            </div>
            <Button type="button" variant="outline" className="shrink-0" onClick={() => void handleDownloadTemplate()}>
              <Download />
              {t('user.downloadTemplate')}
            </Button>
          </div>

          <input
            ref={fileInputRef}
            type="file"
            accept=".xlsx,.xls"
            className="hidden"
            onChange={event => {
              const nextFile = event.target.files?.[0]
              if (nextFile) void handleFile(nextFile)
              event.target.value = ''
            }}
          />
          <div className="relative">
            <button
              type="button"
              disabled={busy}
              aria-label={t('user.parseExcel')}
              onClick={() => fileInputRef.current?.click()}
              onDragEnter={event => {
                event.preventDefault()
                if (!busy) setIsDragging(true)
              }}
              onDragOver={event => {
                event.preventDefault()
                if (!busy) setIsDragging(true)
              }}
              onDragLeave={event => {
                event.preventDefault()
                setIsDragging(false)
              }}
              onDrop={event => {
                event.preventDefault()
                setIsDragging(false)
                if (busy) return
                const dropped = event.dataTransfer.files?.[0]
                if (dropped) void handleFile(dropped)
              }}
              className={cn(
                'flex min-h-[280px] w-full flex-col items-center justify-center gap-2 rounded-xl border-2 border-dashed px-6 py-10 text-center transition-colors',
                isDragging
                  ? 'border-primary bg-primary/5'
                  : 'border-control-border hover:border-primary/60 hover:bg-muted/40',
                busy && 'cursor-not-allowed opacity-60'
              )}
            >
              {parsing ? (
                <Spinner className="size-7 text-muted-foreground" />
              ) : (
                <FileSpreadsheet className="size-8 text-muted-foreground" />
              )}
              <span className="text-sm font-medium">{parsing ? t('user.parsing') : t('user.dropFile')}</span>
              <span className="text-xs text-muted-foreground">{t('user.acceptedTypes')}</span>
              {file ? (
                <span className="max-w-full truncate text-xs text-muted-foreground">
                  {t('user.selectedFile', { name: file.name })}
                </span>
              ) : null}
            </button>

            {parseResult ? (
              <div className="absolute inset-0 flex flex-col justify-center gap-3 overflow-auto rounded-xl border-2 border-primary/40 bg-background/60 p-4 backdrop-blur-sm">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-medium">{t('user.parseResults')}</span>
                  {file ? <span className="max-w-full truncate text-xs text-muted-foreground">{file.name}</span> : null}
                </div>
                <div className="grid grid-cols-2 gap-2 sm:grid-cols-3">
                  <Stat label={t('crud.total')} value={parseResult.totalRows} />
                  <Stat label={t('user.validRows')} value={parseResult.validRows} />
                  <Stat label={t('user.duplicateUser')} value={parseResult.duplicateUserRows} />
                  <Stat label={t('user.duplicateEmail')} value={parseResult.duplicateEmailRows} />
                  <Stat label={t('user.duplicatePhone')} value={parseResult.duplicatePhoneRows} />
                </div>
              </div>
            ) : null}
          </div>

          {parseResult ? (
            <>
              <div className="flex flex-col gap-3 rounded-lg border p-4">
                <span className="text-sm font-medium">{t('user.confirmImport')}</span>
                <PolicySelect
                  label={t('user.duplicateUser')}
                  value={duplicateUser}
                  onChange={setDuplicateUser}
                  disabled={importing}
                />
                <PolicySelect
                  label={t('user.duplicateEmail')}
                  value={duplicateEmail}
                  onChange={setDuplicateEmail}
                  disabled={importing}
                />
                <PolicySelect
                  label={t('user.duplicatePhone')}
                  value={duplicatePhone}
                  onChange={setDuplicatePhone}
                  disabled={importing}
                />
                <div className="flex items-center justify-between gap-3">
                  <span className="text-sm text-muted-foreground">{t('user.defaultStatus')}</span>
                  <Select
                    items={statuses}
                    value={String(defaultStatus)}
                    onValueChange={next => setDefaultStatus(Number(next) as UserStatus)}
                  >
                    <SelectTrigger aria-label={t('user.defaultStatus')} size="sm" className="w-32" disabled={importing}>
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent side="top">
                      <SelectGroup>
                        {statuses.map(option => (
                          <SelectItem key={option.value} value={String(option.value)}>
                            {option.label}
                          </SelectItem>
                        ))}
                      </SelectGroup>
                    </SelectContent>
                  </Select>
                </div>
              </div>
            </>
          ) : null}
        </div>
      </div>

      <DrawerFooter>
        <Button type="button" variant="outline" disabled={busy} onClick={onClose}>
          {t('crud.cancel')}
        </Button>
        {parseResult ? (
          <Button type="button" variant="outline" disabled={busy} onClick={resetUpload}>
            <RotateCcw />
            {t('user.reupload')}
          </Button>
        ) : null}
        <Button
          type="button"
          disabled={!parseResult || parseResult.validRows === 0 || busy}
          onClick={() => void handleImport()}
        >
          {importing ? (
            <>
              <Spinner />
              {t('user.importing')}
            </>
          ) : (
            t('user.startImport')
          )}
        </Button>
      </DrawerFooter>
    </EntityDrawer>
  )
}
