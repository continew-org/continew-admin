import { formatLocalDateTime } from '@/lib/display-date'
import { useI18n } from '@/lib/i18n'
import { CopyableText } from '@/components/copyable-text'
import { DetailField, DetailGrid } from '@/components/detail-field'
import { EntityDrawer } from '@/components/entity-drawer'
import { useLastRecord } from '@/hooks/use-last-record'
import type { FileResp } from '@/lib/api/file'
import { EMPTY_PLACEHOLDER } from '@/lib/constants'

import { FileTypeIcon, fileTypeLabel, formatFileSize } from './file-display'

interface FileDetailDrawerProps {
  /** The row that was clicked; the API has no detail endpoint. */
  readonly file: FileResp | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Read-only field panel for one file or folder. */
export function FileDetailDrawer({ file, open, onClose }: FileDetailDrawerProps) {
  const { t } = useI18n()
  // Keep the last file during the exit animation, because the parent clears the prop when it closes.
  const shownFile = useLastRecord(file)

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={t('file.details')}
      icon={<FileTypeIcon type={shownFile?.type} className="size-4" />}
      width={38}
    >
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
        {shownFile ? (
          <div className="flex flex-col gap-4">
            {shownFile.type === 2 && shownFile.url ? (
              <img
                src={shownFile.url}
                alt={shownFile.originalName}
                className="max-h-48 w-full rounded-lg border bg-muted/30 object-contain"
              />
            ) : null}

            <DetailGrid>
              <DetailField label="ID">
                <CopyableText value={String(shownFile.id)} />
              </DetailField>
              <DetailField label={t('file.originalName')}>{shownFile.originalName || EMPTY_PLACEHOLDER}</DetailField>
              <DetailField label={t('crud.type')}>{fileTypeLabel(shownFile.type, t)}</DetailField>
              <DetailField label={t('file.size')}>
                {shownFile.type === 0 ? '—' : formatFileSize(shownFile.size)}
              </DetailField>
              <DetailField label={t('file.extension')}>{shownFile.extension || EMPTY_PLACEHOLDER}</DetailField>
              <DetailField label={t('file.contentType')}>{shownFile.contentType || EMPTY_PLACEHOLDER}</DetailField>
              <DetailField label={t('file.storage')}>{shownFile.storageName || EMPTY_PLACEHOLDER}</DetailField>
              <DetailField label={t('file.path')}>
                <CopyableText value={shownFile.path} />
              </DetailField>
              <DetailField label="SHA256" className="sm:col-span-2">
                {shownFile.sha256 ? <CopyableText value={shownFile.sha256} /> : EMPTY_PLACEHOLDER}
              </DetailField>
              <DetailField label={t('crud.createdAt')}>
                {formatLocalDateTime(shownFile.createTime) || EMPTY_PLACEHOLDER}
              </DetailField>
              <DetailField label={t('crud.updatedAt')}>
                {formatLocalDateTime(shownFile.updateTime) || EMPTY_PLACEHOLDER}
              </DetailField>
            </DetailGrid>
          </div>
        ) : null}
      </div>
    </EntityDrawer>
  )
}
