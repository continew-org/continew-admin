import { describe, expect, it } from 'vitest'

import type { UserFieldPermissionResp } from '@/lib/api/user'

import {
  buildUserReq,
  createUserFormSchema,
  getBlockedCreateFields,
  isUserFieldRequired,
  isUserFieldWritable,
  toUserFieldPermissionMap,
  type UserFormValues
} from '../src/routes/(main)/(app)/system/user/-components/user-field-policy'

function permission(
  fieldKey: string,
  access: UserFieldPermissionResp['access'],
  writable = true
): UserFieldPermissionResp {
  return { fieldKey, fieldName: fieldKey, writable, access }
}

const values: UserFormValues = {
  nickname: '张三',
  username: 'zhangsan',
  password: 'Password1',
  phone: '13800138000',
  email: 'zhangsan@example.com',
  gender: 1,
  deptId: '10',
  roleIds: ['2'],
  description: 'desc',
  status: 1
}

describe('toUserFieldPermissionMap', () => {
  it('normalizes a non-writable read-write entry to read-only', () => {
    const map = toUserFieldPermissionMap([permission('createTime', 1, false)])

    expect(map.get('createTime')?.access).toBe(2)
    expect(isUserFieldWritable('createTime', map)).toBe(false)
  })

  it('treats fields absent from the metadata as writable', () => {
    const map = toUserFieldPermissionMap([permission('username', 1)])

    expect(isUserFieldWritable('gender', map)).toBe(true)
  })
})

describe('create field policy', () => {
  it('blocks create when a required registered field is not writable', () => {
    const map = toUserFieldPermissionMap([
      permission('username', 2),
      permission('nickname', 1),
      permission('gender', 3),
      permission('deptId', 3),
      permission('roleIds', 2)
    ])

    expect(getBlockedCreateFields(map).map(field => field.fieldKey)).toEqual([
      'username',
      'gender',
      'deptId',
      'roleIds'
    ])
    expect(isUserFieldRequired('username', true, map)).toBe(false)
    expect(isUserFieldRequired('nickname', true, map)).toBe(true)
  })
})

describe('buildUserReq', () => {
  it('omits non-writable fields in create and update payloads', () => {
    const map = toUserFieldPermissionMap([
      permission('username', 1),
      permission('nickname', 2),
      permission('email', 3),
      permission('phone', 2),
      permission('description', 4),
      permission('status', 1),
      permission('deptId', 1)
    ])

    const update = buildUserReq(values, false, map)
    expect(update).toEqual({
      username: 'zhangsan',
      gender: 1,
      deptId: '10',
      roleIds: ['2'],
      status: 1
    })

    const create = buildUserReq(values, true, map)
    expect(create.nickname).toBeUndefined()
    expect(create.email).toBeUndefined()
    expect(create.phone).toBeUndefined()
    expect(create.description).toBeUndefined()
  })

  it('sends explicit null when clearing nullable fields on update, and omits them on create', () => {
    const map = toUserFieldPermissionMap([permission('email', 1), permission('phone', 1), permission('description', 1)])
    const cleared = { ...values, email: ' ', phone: '', description: '' }

    expect(buildUserReq(cleared, false, map)).toMatchObject({ email: null, phone: null, description: null })
    expect(buildUserReq(cleared, true, map)).not.toHaveProperty('email')
    expect(buildUserReq(cleared, true, map)).not.toHaveProperty('phone')
    expect(buildUserReq(cleared, true, map)).not.toHaveProperty('description')
  })
})

describe('createUserFormSchema', () => {
  it('accepts masked values for non-writable fields in edit mode', () => {
    const map = toUserFieldPermissionMap([
      permission('username', 3),
      permission('nickname', 2),
      permission('deptId', 2),
      permission('email', 3)
    ])
    const schema = createUserFormSchema(false, map)

    const result = schema.safeParse({
      ...values,
      username: '138****8000',
      nickname: '',
      deptId: '',
      email: 'ab***@example.com'
    })
    expect(result.success).toBe(true)
  })

  it('keeps create password and writable field rules', () => {
    const map = toUserFieldPermissionMap([permission('username', 1), permission('nickname', 1)])
    const schema = createUserFormSchema(true, map)
    const maxLengthUsername = 'a' + 'b'.repeat(63)

    expect(schema.safeParse({ ...values, password: '' }).success).toBe(false)
    expect(schema.safeParse({ ...values, username: '' }).success).toBe(false)
    expect(schema.safeParse({ ...values, username: maxLengthUsername }).success).toBe(true)
    expect(schema.safeParse({ ...values, username: `${maxLengthUsername}c` }).success).toBe(false)
  })

  it('leaves non-writable required fields lenient so create blocking owns the decision', () => {
    const map = toUserFieldPermissionMap([
      permission('username', 2),
      permission('nickname', 1),
      permission('deptId', 2)
    ])
    const schema = createUserFormSchema(true, map)

    expect(schema.safeParse({ ...values, username: '', deptId: '' }).success).toBe(true)
  })
})
