import { LocalFieldError } from '@/components/local-field-error'
import { useI18n } from '@/lib/i18n'
import * as React from 'react'

import { revalidateLogic, useForm, useSelector } from '@tanstack/react-form'
import { useQueries, useQuery, useQueryClient } from '@tanstack/react-query'

import { Megaphone, UserPlus } from 'lucide-react'

import { z } from 'zod'

import { EntityDrawer } from '@/components/entity-drawer'
import { QueryState } from '@/components/query-state'
import { RequiredMark } from '@/components/required-mark'
import { RichTextEditor } from '@/components/rich-text-editor'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { DrawerFooter } from '@/components/ui/drawer'
import { Field, FieldContent, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field'
import { Input } from '@/components/ui/input'
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Skeleton } from '@/components/ui/skeleton'
import { Spinner } from '@/components/ui/spinner'
import { Switch } from '@/components/ui/switch'
import { toast } from '@/components/ui/toast'
import { useFillFormOnce } from '@/hooks/use-fill-form-once'
import {
  createNotice,
  noticeKeys,
  updateNotice,
  type NoticeDetailResp,
  type NoticeReq,
  type NoticeScope,
  type NoticeStatus
} from '@/lib/api/notice'
import { getUser, listUsers, userKeys } from '@/lib/api/user'

import { NoticeStatusBadge } from './notice-display'
import { NoticePublishTimePicker } from './notice-publish-time-picker'
import { NoticeUserPicker } from './notice-user-picker'
import { useNoticeDetail } from './use-notice-detail'
import { useNoticeDicts } from './use-notice-dicts'

function hasRichText(html: string) {
  return (
    html
      .replace(/<[^>]*>/g, '')
      .replace(/&nbsp;/g, ' ')
      .trim().length > 0
  )
}

const formSchema = z
  .object({
    title: z.string().trim().min(1, 'validation.noticeTitleRequired').max(150, 'validation.noticeTitleLength'),
    type: z.string().min(1, 'validation.noticeCategory'),
    content: z.string().refine(hasRichText, 'validation.noticeContent'),
    noticeScope: z.union([z.literal(1), z.literal(2)]),
    noticeUsers: z.array(z.string()),
    noticeMethods: z.array(z.number()).nullable(),
    isTiming: z.boolean(),
    publishTime: z.string().nullable(),
    isTop: z.boolean()
  })
  .superRefine((value, ctx) => {
    if (value.noticeScope === 2 && value.noticeUsers.length === 0) {
      ctx.addIssue({ code: 'custom', path: ['noticeUsers'], message: 'validation.noticeUsers' })
    }

    if (value.isTiming) {
      if (!value.publishTime) {
        ctx.addIssue({ code: 'custom', path: ['publishTime'], message: 'validation.noticePublishTime' })
      } else if (new Date(value.publishTime.replace(/-/g, '/')) <= new Date()) {
        ctx.addIssue({ code: 'custom', path: ['publishTime'], message: 'validation.noticePastTime' })
      }
    }
  })

type NoticeFormValues = z.infer<typeof formSchema>

const EMPTY_FORM: NoticeFormValues = {
  title: '',
  type: '',
  content: '',
  noticeScope: 1,
  noticeUsers: [],
  noticeMethods: [1],
  isTiming: false,
  publishTime: null,
  isTop: false
}

function toFormValues(detail: NoticeDetailResp): NoticeFormValues {
  return {
    title: detail.title,
    type: detail.type,
    content: detail.content,
    noticeScope: detail.noticeScope,
    noticeUsers: (detail.noticeUsers ?? []).map(String),
    noticeMethods: detail.noticeMethods,
    isTiming: detail.isTiming,
    publishTime: detail.publishTime,
    isTop: detail.isTop
  }
}

interface NoticeFormDrawerProps {
  /** The notice being edited, or `null` to create one. */
  readonly noticeId: string | number | null
  readonly open: boolean
  readonly onClose: () => void
}

/** Creates or edits a notice; every action is a drawer, matching the user management screen. */
export function NoticeFormDrawer({ noticeId, open, onClose }: NoticeFormDrawerProps) {
  const { t, locale } = useI18n()
  const queryClient = useQueryClient()
  const { typeOptions, scopeOptions, methodOptions, statusOptions } = useNoticeDicts()

  const isEdit = noticeId !== null
  const detailQuery = useNoticeDetail(noticeId, { enabled: open })
  const detail = detailQuery.data
  const isPublished = detail?.status === 3

  const usersQuery = useQuery({
    queryKey: userKeys.list({ page: 1, size: 100 }),
    queryFn: ({ signal }) => listUsers({ page: 1, size: 100 }, signal),
    enabled: open
  })
  const users = usersQuery.data?.list ?? []

  const [userPickerOpen, setUserPickerOpen] = React.useState(false)
  const submitStatusRef = React.useRef<NoticeStatus>(3)

  const finish = (message: string) => {
    onClose()
    void queryClient.invalidateQueries({ queryKey: noticeKeys.all })
    toast.add({ title: message, type: 'success' })
  }

  const form = useForm({
    defaultValues: EMPTY_FORM,
    validationLogic: revalidateLogic(),
    validators: { onDynamic: formSchema },
    onSubmit: async ({ value }) => {
      const body: NoticeReq = {
        title: value.title.trim(),
        content: value.content,
        type: value.type,
        noticeScope: value.noticeScope,
        noticeUsers: value.noticeScope === 2 ? value.noticeUsers : null,
        noticeMethods: value.noticeMethods,
        isTiming: value.isTiming,
        publishTime: value.isTiming ? value.publishTime : null,
        isTop: value.isTop,
        status: submitStatusRef.current
      }

      try {
        if (noticeId === null) {
          await createNotice(body)
          finish(t('crud.created'))
          return
        }

        await updateNotice(noticeId, body)
        finish(t('crud.updated'))
      } catch {
        // The HTTP layer already reported the failure.
      }
    }
  })

  useFillFormOnce({
    open,
    isEdit: noticeId !== null,
    entityKey: noticeId,
    record: detail,
    version: detailQuery.dataUpdatedAt,
    buildValues: ({ isEdit: editing, record }) => (editing && record ? toFormValues(record) : EMPTY_FORM),
    apply: values => form.reset(values, { keepDefaultValues: true }),
    onFilled: ({ isEdit: editing }) => {
      if (!editing) setUserPickerOpen(false)
    }
  })

  const submitAs = (status: NoticeStatus) => {
    submitStatusRef.current = status
    void form.handleSubmit()
  }

  const noticeScope = useSelector(form.store, state => state.values.noticeScope)
  const noticeUserIds = useSelector(form.store, state => state.values.noticeUsers)
  const isTiming = useSelector(form.store, state => state.values.isTiming)

  // The first user page covers most picks; ids beyond it are resolved one by one.
  const userNames = new Map(users.map(user => [String(user.id), user.nickname || user.username]))
  const unknownUserIds = noticeScope === 2 ? Array.from(new Set(noticeUserIds.filter(id => !userNames.has(id)))) : []

  const unknownUserQueries = useQueries({
    queries: unknownUserIds.map(id => ({
      queryKey: userKeys.detail(id),
      queryFn: ({ signal }) => getUser(id, signal),
      enabled: open
    }))
  })

  unknownUserQueries.forEach(query => {
    if (query.data) {
      userNames.set(String(query.data.id), query.data.nickname || query.data.username)
    }
  })

  const getUserName = (id: string) => userNames.get(id) ?? t('notice.userId', { id })

  return (
    <EntityDrawer
      open={open}
      onClose={onClose}
      title={isEdit ? t('notice.edit') : t('notice.create')}
      icon={<Megaphone className="size-4" />}
      badge={isEdit && detail ? <NoticeStatusBadge status={detail.status} options={statusOptions} /> : undefined}
      width={48}
      canClose={() => !form.state.isSubmitting}
    >
      {!isEdit || (detail && !detailQuery.isError && detailQuery.fetchStatus === 'idle') ? (
        <form
          noValidate
          className="flex min-h-0 flex-1 flex-col"
          onSubmit={event => {
            event.preventDefault()
            submitAs(3)
          }}
        >
          <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain p-4">
            <FieldGroup className="grid gap-4 sm:grid-cols-2">
              <form.Field name="title">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel>
                        {t('crud.title')}
                        <RequiredMark />
                      </FieldLabel>
                      <Input
                        name="title"
                        value={field.state.value}
                        maxLength={150}
                        placeholder={t('notice.enterTitle')}
                        aria-invalid={invalid}
                        onChange={event => field.handleChange(event.target.value)}
                        onBlur={field.handleBlur}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="type">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('notice.category')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={typeOptions}
                        value={field.state.value}
                        onValueChange={value => field.handleChange(value ?? '')}
                      >
                        <SelectTrigger className="w-full" aria-invalid={invalid}>
                          <SelectValue placeholder={t('validation.noticeCategory')} />
                        </SelectTrigger>
                        <SelectContent alignItemWithTrigger={false}>
                          <SelectGroup>
                            {typeOptions.map(option => (
                              <SelectItem key={option.value} value={option.value}>
                                {option.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="noticeScope">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5" data-invalid={invalid}>
                      <FieldLabel>
                        {t('notice.scope')}
                        <RequiredMark />
                      </FieldLabel>
                      <Select
                        items={scopeOptions}
                        value={String(field.state.value)}
                        disabled={isPublished}
                        onValueChange={value => field.handleChange(Number(value) as NoticeScope)}
                      >
                        <SelectTrigger className="w-full" aria-invalid={invalid} disabled={isPublished}>
                          <SelectValue placeholder={t('notice.selectAudience')} />
                        </SelectTrigger>
                        <SelectContent alignItemWithTrigger={false}>
                          <SelectGroup>
                            {scopeOptions.map(option => (
                              <SelectItem key={option.value} value={option.value}>
                                {option.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>

              {noticeScope === 2 && (
                <form.Field name="noticeUsers">
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                        <FieldLabel>
                          {t('notice.selectedUsers')}
                          <RequiredMark />
                        </FieldLabel>
                        <div className="flex flex-col gap-2 rounded-lg border p-3">
                          {field.state.value.length > 0 ? (
                            <div className="flex flex-wrap gap-1">
                              {field.state.value.map(id => (
                                <Badge key={id} variant="secondary" className="font-normal">
                                  {getUserName(id)}
                                </Badge>
                              ))}
                            </div>
                          ) : (
                            <p className="text-sm text-muted-foreground">{t('notice.noUsers')}</p>
                          )}
                          <Button
                            type="button"
                            variant="outline"
                            size="sm"
                            className="self-start"
                            disabled={isPublished}
                            onClick={() => setUserPickerOpen(true)}
                          >
                            <UserPlus />
                            {t('notice.chooseUsers')}
                          </Button>
                        </div>
                        <FieldDescription>
                          {isPublished ? t('notice.recipientsLocked') : t('notice.recipientsHint')}
                        </FieldDescription>
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              )}

              <form.Field name="noticeMethods">
                {field => {
                  const selectedMethods = (field.state.value ?? []).map(String)
                  const methodLabels = methodOptions
                    .filter(option => selectedMethods.includes(option.value))
                    .map(option => option.label)
                    .join(locale === 'zh-CN' ? '、' : ', ')

                  return (
                    <Field className="gap-1.5 sm:col-span-2">
                      <FieldLabel>{t('notice.methods')}</FieldLabel>
                      <Select
                        multiple
                        items={methodOptions}
                        value={selectedMethods}
                        disabled={isPublished}
                        onValueChange={values => field.handleChange(values.map(Number))}
                      >
                        <SelectTrigger className="w-full">
                          <SelectValue placeholder={t('notice.chooseMethods')}>
                            {() => methodLabels || t('notice.chooseMethods')}
                          </SelectValue>
                        </SelectTrigger>
                        <SelectContent alignItemWithTrigger={false}>
                          <SelectGroup>
                            {methodOptions.map(option => (
                              <SelectItem key={option.value} value={option.value}>
                                {option.label}
                              </SelectItem>
                            ))}
                          </SelectGroup>
                        </SelectContent>
                      </Select>
                      <FieldDescription>{t('notice.methodsHint')}</FieldDescription>
                    </Field>
                  )
                }}
              </form.Field>

              <form.Field name="isTiming">
                {field => (
                  <Field className="sm:col-span-2" orientation="horizontal">
                    <FieldContent>
                      <FieldLabel>{t('notice.schedule')}</FieldLabel>
                      <FieldDescription>
                        {field.state.value ? t('notice.scheduleHint') : t('notice.immediateHint')}
                      </FieldDescription>
                    </FieldContent>
                    <Switch
                      checked={field.state.value}
                      disabled={isPublished}
                      onCheckedChange={checked => field.handleChange(checked)}
                    />
                  </Field>
                )}
              </form.Field>

              {isTiming && (
                <form.Field name="publishTime">
                  {field => {
                    const invalid = field.state.meta.errors.length > 0

                    return (
                      <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                        <FieldLabel>
                          {t('notice.publishTime')}
                          <RequiredMark />
                        </FieldLabel>
                        <NoticePublishTimePicker
                          value={field.state.value}
                          disabled={isPublished}
                          invalid={invalid}
                          onChange={value => field.handleChange(value)}
                        />
                        <LocalFieldError errors={field.state.meta.errors} />
                      </Field>
                    )
                  }}
                </form.Field>
              )}

              <form.Field name="isTop">
                {field => (
                  <Field className="sm:col-span-2" orientation="horizontal">
                    <FieldContent>
                      <FieldLabel>{t('shell.pinned')}</FieldLabel>
                      <FieldDescription>{t('notice.pinHint')}</FieldDescription>
                    </FieldContent>
                    <Switch checked={field.state.value} onCheckedChange={checked => field.handleChange(checked)} />
                  </Field>
                )}
              </form.Field>

              <form.Field name="content">
                {field => {
                  const invalid = field.state.meta.errors.length > 0

                  return (
                    <Field className="gap-1.5 sm:col-span-2" data-invalid={invalid}>
                      <FieldLabel>
                        {t('notice.content')}
                        <RequiredMark />
                      </FieldLabel>
                      <RichTextEditor
                        value={field.state.value}
                        invalid={invalid}
                        onChange={html => field.handleChange(html)}
                      />
                      <LocalFieldError errors={field.state.meta.errors} />
                    </Field>
                  )
                }}
              </form.Field>
            </FieldGroup>
          </div>

          <DrawerFooter>
            <form.Subscribe selector={state => state.isSubmitting}>
              {isSubmitting => (
                <>
                  <Button type="button" variant="outline" disabled={isSubmitting} onClick={onClose}>
                    {t('crud.cancel')}
                  </Button>
                  {!isPublished ? (
                    <Button type="button" variant="outline" disabled={isSubmitting} onClick={() => submitAs(1)}>
                      {t('notice.saveDraft')}
                    </Button>
                  ) : null}
                  <Button type="button" disabled={isSubmitting} onClick={() => submitAs(3)}>
                    {isSubmitting ? (
                      <>
                        <Spinner />
                        {isPublished ? t('crud.saving') : t('notice.publishing')}
                      </>
                    ) : isPublished ? (
                      t('crud.save')
                    ) : (
                      t('notice.publish')
                    )}
                  </Button>
                </>
              )}
            </form.Subscribe>
          </DrawerFooter>
        </form>
      ) : detailQuery.isError ? (
        <div className="flex min-h-0 flex-1 flex-col">
          <QueryState state="error" className="p-6" onRetry={() => void detailQuery.refetch()} />
          <DrawerFooter>
            <Button type="button" variant="outline" onClick={onClose}>
              {t('crud.cancel')}
            </Button>
          </DrawerFooter>
        </div>
      ) : (
        <NoticeFormSkeleton onClose={onClose} />
      )}

      <NoticeUserPicker
        open={userPickerOpen && !isPublished}
        selected={noticeUserIds}
        onClose={() => setUserPickerOpen(false)}
        onConfirm={ids => {
          form.setFieldValue('noticeUsers', ids)
          setUserPickerOpen(false)
        }}
      />
    </EntityDrawer>
  )
}

function NoticeFormSkeleton({ onClose }: { onClose: () => void }) {
  const { t } = useI18n()
  return (
    <div className="flex min-h-0 flex-1 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto p-4">
        <div className="grid gap-4 sm:grid-cols-2">
          {Array.from({ length: 8 }, (_, index) => (
            <div
              key={index}
              className={index === 0 || index === 7 ? 'flex flex-col gap-1.5 sm:col-span-2' : 'flex flex-col gap-1.5'}
            >
              <Skeleton className="h-3.5 w-16" />
              <Skeleton className="h-9 w-full" />
            </div>
          ))}
        </div>
      </div>
      <DrawerFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          {t('crud.cancel')}
        </Button>
      </DrawerFooter>
    </div>
  )
}
