import * as React from 'react'

import { FileText, ImagePlus, Upload, X } from 'lucide-react'

import { Button } from '@/components/ui/button'
import { Field, FieldDescription, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { toast } from '@/components/ui/toast'
import { uploadFile } from '@/lib/api/common'
import { cn } from 'cn'

interface MediaUploadFieldProps {
  readonly value?: string | null
  readonly onChange: (value: string | null) => void
  readonly kind?: 'image' | 'file'
  readonly accept?: string
  readonly maxSizeMB?: number
  readonly label?: string
  readonly description?: string
  readonly disabled?: boolean
}

const PREVIEW_BOX_CLASS =
  'group relative flex size-16 shrink-0 items-center justify-center overflow-hidden rounded-lg border border-border bg-muted/20'

function matchesAccept(file: File, accept: string) {
  return accept.split(',').some(rawRule => {
    const rule = rawRule.trim().toLowerCase()
    if (!rule || rule === '*/*') return true
    if (rule.endsWith('/*')) return file.type.toLowerCase().startsWith(rule.slice(0, -1))
    return file.type.toLowerCase() === rule || file.name.toLowerCase().endsWith(rule)
  })
}

function fileNameFromUrl(value: string) {
  const clean = value.split('?')[0].split('#')[0]
  const name = clean.substring(clean.lastIndexOf('/') + 1)
  try {
    return decodeURIComponent(name) || '查看文件'
  } catch {
    return name || '查看文件'
  }
}

/** Uploads one image or file and stores its URL; the business table only keeps the URL string. */
export function MediaUploadField({
  value,
  onChange,
  kind = 'image',
  accept,
  maxSizeMB,
  label,
  description,
  disabled = false
}: MediaUploadFieldProps) {
  const inputRef = React.useRef<HTMLInputElement>(null)
  const [uploading, setUploading] = React.useState(false)
  const isImage = kind === 'image'
  const resolvedAccept = accept ?? (isImage ? 'image/*' : '*/*')

  const handleFileChange = async (event: React.ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (!file) return

    if (!matchesAccept(file, resolvedAccept)) {
      toast.add({ title: '文件类型不符合要求', type: 'error' })
      return
    }
    if (maxSizeMB && file.size > maxSizeMB * 1024 * 1024) {
      toast.add({ title: `文件大小不能超过 ${maxSizeMB} MB`, type: 'error' })
      return
    }

    setUploading(true)
    try {
      const result = await uploadFile(file)
      onChange(result.url)
    } catch {
      // The HTTP layer already reported the failure.
    } finally {
      setUploading(false)
    }
  }

  const preview = value ? (
    isImage ? (
      <img src={value} alt="" className="size-full object-contain p-1.5" />
    ) : (
      <a
        href={value}
        target="_blank"
        rel="noreferrer"
        className="flex max-w-full items-center gap-1 px-2 text-xs text-primary"
      >
        <FileText className="size-4 shrink-0" />
        <span className="truncate">{fileNameFromUrl(value)}</span>
      </a>
    )
  ) : isImage ? (
    <ImagePlus className="size-5 text-muted-foreground/50" />
  ) : (
    <FileText className="size-5 text-muted-foreground/50" />
  )

  return (
    <Field>
      {label ? <FieldLabel>{label}</FieldLabel> : null}
      {description ? <FieldDescription>{description}</FieldDescription> : null}
      <div className="flex items-center gap-2">
        <Input
          ref={inputRef}
          type="file"
          accept={resolvedAccept}
          className="hidden"
          onChange={handleFileChange}
          disabled={disabled || uploading}
        />
        <Button
          type="button"
          size="icon-lg"
          className={cn(PREVIEW_BOX_CLASS, 'hover:bg-muted/40')}
          disabled={disabled || uploading}
          onClick={() => inputRef.current?.click()}
        >
          {uploading ? <Spinner /> : preview}
          {!uploading ? (
            <span
              className={cn(
                'absolute inset-0 flex items-center justify-center bg-black/45 text-white opacity-0 transition-opacity',
                'group-hover:opacity-100'
              )}
            >
              <Upload className="size-4" />
            </span>
          ) : null}
        </Button>
        {value ? (
          <Button
            type="button"
            variant="ghost"
            size="icon-xs"
            disabled={disabled || uploading}
            onClick={() => onChange(null)}
          >
            <X />
          </Button>
        ) : null}
      </div>
    </Field>
  )
}
