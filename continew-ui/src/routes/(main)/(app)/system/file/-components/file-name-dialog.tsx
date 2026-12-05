import { t as translateNow } from '@/lib/i18n/messages'
import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle
} from '@/components/ui/dialog'
import { Field, FieldError, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { createDir, updateFile, type FileResp } from '@/lib/api/file'

type FileNameDialogMode = 'createDir' | 'rename'

interface FileNameDialogProps {
  readonly open: boolean
  readonly mode: FileNameDialogMode
  /** The folder that receives a new directory, or the file's own parent path when renaming. */
  readonly parentPath: string
  readonly file?: FileResp | null
  readonly onClose: () => void
  readonly onCompleted: () => void
}

/** Creates a directory or renames a file, both of which are just a name in this API. */
export function FileNameDialog({ open, mode, parentPath, file, onClose, onCompleted }: FileNameDialogProps) {
  const { t } = useI18n()
  const [name, setName] = React.useState('')
  const [error, setError] = React.useState<'validation.fileName' | 'validation.fileNameSeparator' | null>(null)
  const [isSubmitting, setIsSubmitting] = React.useState(false)
  const isCreate = mode === 'createDir'

  React.useEffect(() => {
    if (!open) {
      return
    }

    setName(isCreate ? '' : (file?.originalName ?? ''))
    setError(null)
  }, [open, isCreate, file])

  const submit = async () => {
    const trimmed = name.trim()

    if (!trimmed) {
      setError('validation.fileName')
      return
    }

    if (/[\\/]/.test(trimmed)) {
      setError('validation.fileNameSeparator')
      return
    }

    if (!isCreate && !file) {
      return
    }

    setIsSubmitting(true)

    try {
      if (isCreate) {
        await createDir(parentPath, trimmed)
      } else if (file) {
        await updateFile(file.id, { originalName: trimmed, parentPath: file.parentPath })
      }

      toast.add({ title: isCreate ? translateNow('file.created') : translateNow('crud.updated'), type: 'success' })
      onCompleted()
      onClose()
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setIsSubmitting(false)
    }
  }

  return (
    <Dialog
      open={open}
      onOpenChange={nextOpen => {
        if (!nextOpen && !isSubmitting) {
          onClose()
        }
      }}
    >
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{isCreate ? t('file.createFolder') : t('file.rename')}</DialogTitle>
          <DialogDescription>
            {isCreate
              ? t('file.createAt', { path: parentPath === '/' ? t('crud.root') : parentPath })
              : t('file.renameHint')}
          </DialogDescription>
        </DialogHeader>

        <form
          className="flex flex-col gap-4"
          onSubmit={event => {
            event.preventDefault()
            void submit()
          }}
        >
          <Field className="gap-1.5" data-invalid={Boolean(error)}>
            <FieldLabel htmlFor="file-name">{t('crud.name')}</FieldLabel>
            <Input
              id="file-name"
              value={name}
              autoFocus
              disabled={isSubmitting}
              aria-invalid={Boolean(error)}
              aria-describedby={error ? 'file-name-error' : undefined}
              placeholder={isCreate ? t('file.enterFolderName') : t('validation.fileName')}
              onChange={event => {
                setName(event.target.value)
                setError(null)
              }}
            />
            {error ? <FieldError id="file-name-error">{t(error)}</FieldError> : null}
          </Field>

          <DialogFooter>
            <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
              {t('crud.cancel')}
            </Button>
            <Button type="submit" disabled={isSubmitting}>
              {isSubmitting ? (
                <>
                  <Spinner />
                  {isCreate ? t('crud.creating') : t('crud.saving')}
                </>
              ) : isCreate ? (
                t('crud.create')
              ) : (
                t('crud.save')
              )}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
