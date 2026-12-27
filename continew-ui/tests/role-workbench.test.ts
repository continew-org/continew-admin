import { describe, expect, it } from 'vitest'

import type { DataResourceFieldResp, DataResourceResp, DataRuleResp } from '@/lib/api/data-rule'
import type { DeptResp } from '@/lib/api/dept'
import type { RolePermissionResp, RoleResp } from '@/lib/api/role'

import {
  buildDataPermissionPayload,
  countDataPermissionChanges,
  defaultFieldAccess,
  type DataPermissionFormValues,
  filterRoles,
  groupDataPermissionResources,
  hasMissingCustomScopeDept,
  mergeSavedDataPermission,
  normalizeRoleTab,
  pickFallbackRoleId,
  resolveFieldAccess,
  resolveRolePermissionMenuIds,
  toCheckableDeptNodes,
  toDataPermissionFormValues,
  toDataPermissionFormValuesFromPayload
} from '../src/routes/(main)/(app)/system/role/-components/role-workbench'

function role(id: number, overrides: Partial<RoleResp> = {}): RoleResp {
  return {
    id,
    name: `角色${id}`,
    code: `role_${id}`,
    dataScope: 1,
    sort: id,
    isSystem: false,
    description: null,
    ...overrides
  }
}

function field(
  id: number,
  fieldKey: string,
  fieldName = fieldKey,
  overrides: Partial<DataResourceFieldResp> = {}
): DataResourceFieldResp {
  return {
    id,
    fieldKey,
    fieldName,
    valueType: 'STRING',
    operators: null,
    writable: true,
    maskType: 'NONE',
    sort: id,
    ...overrides
  }
}

function resource(
  id: number,
  name: string,
  fields: DataResourceFieldResp[] = [],
  overrides: Partial<DataResourceResp> = {}
): DataResourceResp {
  return {
    id,
    resourceKey: `resource_${id}`,
    name,
    menuId: null,
    description: null,
    adminExempt: false,
    status: 1,
    sort: id,
    fields,
    ...overrides
  }
}

function rule(id: number, resourceId: number, name: string, overrides: Partial<DataRuleResp> = {}): DataRuleResp {
  return {
    id,
    resourceId,
    resourceKey: `resource_${resourceId}`,
    resourceName: `资源${resourceId}`,
    name,
    description: null,
    status: 1,
    sort: id,
    conditions: [],
    ...overrides
  }
}

const baseValues: DataPermissionFormValues = {
  dataScope: 1,
  deptIds: [],
  deptCheckStrictly: false,
  ruleIds: [],
  fieldAccess: {}
}

describe('normalizeRoleTab', () => {
  it('falls back to overview for an unknown value', () => {
    expect(normalizeRoleTab('data')).toBe('data')
    expect(normalizeRoleTab('unknown')).toBe('overview')
    expect(normalizeRoleTab(undefined)).toBe('overview')
  })
})

describe('filterRoles', () => {
  const roles = [
    role(1, { name: '管理员', code: 'admin', description: '系统管理员' }),
    role(2, { name: '运营专员', code: 'operator', description: '内容运营' })
  ]

  it('matches name, code and description case-insensitively', () => {
    expect(filterRoles(roles, '管理').map(item => item.id)).toEqual([1])
    expect(filterRoles(roles, 'OPERATOR').map(item => item.id)).toEqual([2])
    expect(filterRoles(roles, '内容').map(item => item.id)).toEqual([2])
  })

  it('returns every role for a blank keyword', () => {
    expect(filterRoles(roles, '   ')).toHaveLength(2)
  })
})

describe('pickFallbackRoleId', () => {
  const roles = [role(1), role(2), role(3)]

  it('prefers the next sibling, then the previous one', () => {
    expect(pickFallbackRoleId(roles, 2)).toBe('3')
    expect(pickFallbackRoleId(roles, 3)).toBe('2')
    expect(pickFallbackRoleId(roles, 1)).toBe('2')
  })

  it('falls back to the first row when the removed id is absent', () => {
    expect(pickFallbackRoleId(roles, 99)).toBe('1')
    expect(pickFallbackRoleId([], 1)).toBeNull()
  })
})

describe('buildDataPermissionPayload', () => {
  const resources = [resource(10, '用户', [field(1, 'name'), field(2, 'phone'), field(3, 'email')])]

  it('dedupes custom departments and only sends non-default field policies', () => {
    const payload = buildDataPermissionPayload(
      {
        dataScope: 5,
        deptIds: ['3', '3', '1'],
        deptCheckStrictly: true,
        ruleIds: [2, 2, 1],
        fieldAccess: { 1: 1, 2: 3, 3: 4 }
      },
      resources
    )

    expect(payload).toEqual({
      dataScope: 5,
      deptIds: ['3', '1'],
      deptCheckStrictly: true,
      ruleIds: [2, 1],
      fields: [
        { resourceFieldId: 2, access: 3 },
        { resourceFieldId: 3, access: 4 }
      ]
    })
  })

  it('clears departments and the strict flag for a non-custom scope', () => {
    const payload = buildDataPermissionPayload(
      { ...baseValues, dataScope: 2, deptIds: ['1'], deptCheckStrictly: true },
      resources
    )

    expect(payload.deptIds).toEqual([])
    expect(payload.deptCheckStrictly).toBe(false)
  })

  it('defaults non-writable fields to read-only and omits that default from the payload', () => {
    const withSystemField = [
      resource(10, '用户', [field(1, 'nickname'), field(2, 'createTime', '创建时间', { writable: false })])
    ]

    expect(defaultFieldAccess(withSystemField[0].fields[1])).toBe(2)
    expect(resolveFieldAccess(withSystemField[0].fields[1], { 2: 1 })).toBe(2)
    expect(buildDataPermissionPayload({ ...baseValues, fieldAccess: { 2: 2 } }, withSystemField).fields).toEqual([])
    expect(buildDataPermissionPayload({ ...baseValues, fieldAccess: { 2: 4 } }, withSystemField).fields).toEqual([
      { resourceFieldId: 2, access: 4 }
    ])
  })
})

describe('mergeSavedDataPermission', () => {
  const resources = [
    resource(10, '用户', [
      field(1, 'name', '姓名'),
      field(2, 'phone', '手机号'),
      field(8, 'createTime', '创建时间', { writable: false })
    ])
  ]
  const rules = [rule(100, 10, '仅本人'), rule(200, 10, '本部门数据')]
  const current = {
    dataScope: 1 as const,
    deptIds: ['9'],
    deptCheckStrictly: false,
    resources,
    rules,
    ruleIds: [100],
    fields: [
      {
        resourceFieldId: 1,
        fieldKey: 'name',
        fieldName: '姓名',
        writable: true,
        maskType: 'NONE',
        access: 4 as const
      }
    ]
  }

  it('rebuilds fields from resources and keeps resources and rules untouched', () => {
    const merged = mergeSavedDataPermission(current, {
      dataScope: 5,
      deptIds: ['3', '3', '1'],
      deptCheckStrictly: true,
      ruleIds: [200, 200, 100],
      fields: [
        { resourceFieldId: 2, access: 3 },
        { resourceFieldId: 8, access: 1 }
      ]
    })

    expect(merged.resources).toBe(resources)
    expect(merged.rules).toBe(rules)
    expect(merged.dataScope).toBe(5)
    expect(merged.deptIds).toEqual(['3', '1'])
    expect(merged.deptCheckStrictly).toBe(true)
    expect(merged.ruleIds).toEqual([200, 100])
    expect(merged.fields).toEqual([
      { resourceFieldId: 1, fieldKey: 'name', fieldName: '姓名', writable: true, maskType: 'NONE', access: 1 },
      { resourceFieldId: 2, fieldKey: 'phone', fieldName: '手机号', writable: true, maskType: 'NONE', access: 3 },
      {
        resourceFieldId: 8,
        fieldKey: 'createTime',
        fieldName: '创建时间',
        writable: false,
        maskType: 'NONE',
        access: 2
      }
    ])
  })

  it('clears department input when the saved scope is not custom', () => {
    const merged = mergeSavedDataPermission(current, {
      dataScope: 2,
      deptIds: ['3'],
      deptCheckStrictly: true,
      ruleIds: [],
      fields: []
    })

    expect(merged.deptIds).toEqual([])
    expect(merged.deptCheckStrictly).toBe(false)
    expect(merged.fields.every(item => item.access === 1 || (item.resourceFieldId === 8 && item.access === 2))).toBe(
      true
    )
  })
})

describe('resolveRolePermissionMenuIds', () => {
  const permissionTree: RolePermissionResp[] = [
    {
      id: 1,
      title: '系统管理',
      parentId: 0,
      type: 1,
      permission: null,
      children: [
        {
          id: 2,
          title: '用户管理',
          parentId: 1,
          type: 2,
          permission: null,
          children: [
            {
              id: 21,
              title: '查询',
              parentId: 2,
              type: 3,
              permission: 'system:user:list'
            }
          ]
        },
        {
          id: 3,
          title: '角色管理',
          parentId: 1,
          type: 2,
          permission: null
        }
      ]
    }
  ]

  it('adds missing ancestors to the saved menu ids in cascade mode', () => {
    expect(resolveRolePermissionMenuIds(permissionTree, ['21'], false).sort()).toEqual(['1', '2', '21'])
    expect(resolveRolePermissionMenuIds(permissionTree, ['3'], false).sort()).toEqual(['1', '3'])
  })

  it('submits only the selected real ids in independent mode', () => {
    expect(resolveRolePermissionMenuIds(permissionTree, ['21'], true)).toEqual(['21'])
    expect(resolveRolePermissionMenuIds(permissionTree, ['3', '3'], true)).toEqual(['3'])
  })

  it('dedupes selected ids while adding ancestors in cascade mode', () => {
    expect(resolveRolePermissionMenuIds(permissionTree, ['1', '3', '3'], false).sort()).toEqual(['1', '3'])
    expect(resolveRolePermissionMenuIds(permissionTree, [], false)).toEqual([])
  })
})

describe('countDataPermissionChanges', () => {
  it('ignores rule order and default field access', () => {
    const current: DataPermissionFormValues = {
      ...baseValues,
      ruleIds: [3, 1, 2],
      fieldAccess: { 1: 1 }
    }
    const baseline: DataPermissionFormValues = {
      ...baseValues,
      ruleIds: [1, 2, 3]
    }

    expect(countDataPermissionChanges(current, baseline)).toBe(0)
  })

  it('counts each changed section once', () => {
    const baseline: DataPermissionFormValues = {
      ...baseValues,
      dataScope: 5,
      deptIds: ['1', '2'],
      deptCheckStrictly: false,
      ruleIds: [1],
      fieldAccess: { 1: 1 }
    }
    const current: DataPermissionFormValues = {
      dataScope: 5,
      deptIds: ['2'],
      deptCheckStrictly: true,
      ruleIds: [1, 2],
      fieldAccess: { 1: 3 }
    }

    expect(countDataPermissionChanges(current, baseline)).toBe(4)
  })

  it('counts non-writable field changes relative to its read-only default', () => {
    const resources = [
      resource(10, '用户', [field(1, 'name'), field(8, 'createTime', '创建时间', { writable: false })])
    ]
    const baseline: DataPermissionFormValues = { ...baseValues, fieldAccess: { 1: 1, 8: 2 } }

    expect(countDataPermissionChanges(baseline, baseline, resources)).toBe(0)
    expect(countDataPermissionChanges({ ...baseline, fieldAccess: { 1: 1, 8: 2 } }, baseValues, resources)).toBe(0)
    expect(countDataPermissionChanges({ ...baseline, fieldAccess: { 1: 1, 8: 3 } }, baseline, resources)).toBe(1)
    expect(countDataPermissionChanges({ ...baseline, fieldAccess: { 1: 1, 8: 4 } }, baseline, resources)).toBe(1)
  })

  it('normalizes legacy read-write on a non-writable field to its read-only default', () => {
    const resources = [
      resource(10, '用户', [field(1, 'name'), field(8, 'createTime', '创建时间', { writable: false })])
    ]

    expect(countDataPermissionChanges({ ...baseValues, fieldAccess: { 1: 1, 8: 1 } }, baseValues, resources)).toBe(0)
    expect(countDataPermissionChanges({ ...baseValues, fieldAccess: { 1: 2 } }, baseValues, resources)).toBe(1)
  })

  it('does not count department changes while the scope is not custom', () => {
    const baseline: DataPermissionFormValues = { ...baseValues, dataScope: 3, deptIds: ['1'] }
    const current: DataPermissionFormValues = { ...baseValues, dataScope: 3, deptIds: ['2'] }

    expect(countDataPermissionChanges(current, baseline)).toBe(0)
  })
})

describe('toCheckableDeptNodes', () => {
  const depts: DeptResp[] = [
    { id: 1, parentId: 0, name: '总部' },
    {
      id: 2,
      parentId: 1,
      name: '仅导航节点',
      navigationOnly: true,
      children: [{ id: 3, parentId: 2, name: '研发部' }]
    }
  ]

  it('disables navigation-only departments but keeps them visible as hierarchy', () => {
    const nodes = toCheckableDeptNodes(depts)

    expect(nodes[0]).toMatchObject({ id: '1', label: '总部' })
    expect(nodes[0].disabled).toBeUndefined()
    expect(nodes[1]).toMatchObject({ id: '2', label: '仅导航节点', disabled: true })
    expect(nodes[1].children?.[0]).toMatchObject({ id: '3', label: '研发部' })
    expect(nodes[1].children?.[0].disabled).toBeUndefined()
  })
})

describe('hasMissingCustomScopeDept', () => {
  it('requires at least one department only for the custom scope', () => {
    expect(hasMissingCustomScopeDept({ dataScope: 5, deptIds: [] })).toBe(true)
    expect(hasMissingCustomScopeDept({ dataScope: 5, deptIds: ['1'] })).toBe(false)
    expect(hasMissingCustomScopeDept({ dataScope: 4, deptIds: [] })).toBe(false)
  })
})

describe('toDataPermissionFormValuesFromPayload', () => {
  const resources = [resource(10, '用户', [field(1, 'name'), field(8, 'createTime', '创建时间', { writable: false })])]

  it('normalizes non-custom scope and dedupes ids from the saved payload', () => {
    const values = toDataPermissionFormValuesFromPayload(
      {
        dataScope: 2,
        deptIds: ['1'],
        deptCheckStrictly: true,
        ruleIds: [2, 2, 1],
        fields: []
      },
      resources
    )

    expect(values).toEqual({
      dataScope: 2,
      deptIds: [],
      deptCheckStrictly: false,
      ruleIds: [2, 1],
      fieldAccess: {}
    })
  })

  it('keeps only non-default normalized field access from the saved payload', () => {
    const values = toDataPermissionFormValuesFromPayload(
      {
        dataScope: 5,
        deptIds: ['3', '3', '1'],
        deptCheckStrictly: true,
        ruleIds: [1],
        fields: [
          { resourceFieldId: 1, access: 2 },
          { resourceFieldId: 8, access: 4 }
        ]
      },
      resources
    )

    expect(values).toEqual({
      dataScope: 5,
      deptIds: ['3', '1'],
      deptCheckStrictly: true,
      ruleIds: [1],
      fieldAccess: { 1: 2, 8: 4 }
    })
    expect(countDataPermissionChanges(values, values, resources)).toBe(0)
  })

  it('normalizes legacy read-write on a non-writable field to the read-only default', () => {
    const values = toDataPermissionFormValuesFromPayload(
      {
        dataScope: 1,
        deptIds: [],
        deptCheckStrictly: false,
        ruleIds: [],
        fields: [{ resourceFieldId: 8, access: 1 }]
      },
      resources
    )

    expect(values.fieldAccess).toEqual({})
  })
})

describe('toDataPermissionFormValues', () => {
  it('normalizes a legacy read-write value on a non-writable field to read-only', () => {
    const values = toDataPermissionFormValues({
      dataScope: 1,
      deptIds: [],
      deptCheckStrictly: false,
      resources: [],
      rules: [],
      ruleIds: [],
      fields: [
        {
          resourceFieldId: 8,
          fieldKey: 'createTime',
          fieldName: '创建时间',
          maskType: 'NONE',
          writable: false,
          access: 1
        }
      ]
    })

    expect(values.fieldAccess[8]).toBe(2)
  })
})

describe('groupDataPermissionResources', () => {
  const resources = [
    resource(10, '用户', [field(1, 'name', '姓名'), field(2, 'phone', '手机号')]),
    resource(20, '订单')
  ]
  const rules = [rule(100, 10, '仅本人'), rule(200, 20, '本部门数据')]

  it('groups rules and fields by resource', () => {
    const groups = groupDataPermissionResources(resources, rules, '', false, {})

    expect(groups.map(group => group.id)).toEqual([10, 20])
    expect(groups[0].rules.map(item => item.id)).toEqual([100])
    expect(groups[0].fields.map(item => item.id)).toEqual([1, 2])
    expect(groups[1].rules.map(item => item.id)).toEqual([200])
  })

  it('keeps orphan rules visible under a disabled placeholder group', () => {
    const groups = groupDataPermissionResources(
      resources,
      [...rules, rule(300, 99, '孤儿规则', { resourceName: '已删除资源' })],
      '',
      false,
      {}
    )

    const orphan = groups.find(group => group.id === 99)
    expect(orphan?.name).toBe('已删除资源')
    expect(orphan?.disabled).toBe(true)
    expect(orphan?.rules.map(item => item.id)).toEqual([300])
  })

  it('searches rules and fields, and hides groups with no match', () => {
    const byField = groupDataPermissionResources(resources, rules, '手机', false, {})
    expect(byField.map(group => group.id)).toEqual([10])

    const byRule = groupDataPermissionResources(resources, rules, '本部门', false, {})
    expect(byRule.map(group => group.id)).toEqual([20])
  })

  it('keeps only fields whose access differs from the baseline', () => {
    const contract = [resource(30, '合同', [field(1, 'party'), field(2, 'amount')])]

    const changed = groupDataPermissionResources(contract, [], '', true, { 1: 1, 2: 4 }, { 1: 4 })
    expect(changed[0]?.fields.map(item => item.id)).toEqual([1, 2])

    const unchanged = groupDataPermissionResources(contract, [], '', true, { 1: 4 }, { 1: 4 })
    expect(unchanged).toEqual([])

    const noMatch = groupDataPermissionResources(contract, [], '', true, {}, {})
    expect(noMatch).toEqual([])
  })

  it('compares non-writable fields against their read-only default', () => {
    const systemField = field(2, 'createTime', '创建时间', { writable: false })
    const contract = [resource(30, '合同', [systemField])]

    expect(groupDataPermissionResources(contract, [], '', true, { 2: 2 }, {})).toEqual([])
    expect(groupDataPermissionResources(contract, [], '', true, { 2: 4 }, {})[0]?.fields.map(item => item.id)).toEqual([
      2
    ])
  })
})
