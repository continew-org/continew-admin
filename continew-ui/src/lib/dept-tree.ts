import { Building2 } from 'lucide-react'

import type { TreeNodeData } from '@/components/ui/tree'
import type { DeptResp } from '@/lib/api/dept'

/** Finds the department with the given stringified id anywhere in the tree. */
export function findDept(nodes: DeptResp[], id: string): DeptResp | null {
  for (const node of nodes) {
    if (String(node.id) === id) {
      return node
    }
    const found = findDept(node.children ?? [], id)
    if (found) {
      return found
    }
  }
  return null
}

/**
 * Appends a disabled stand-in for a saved department that is missing from the selectable tree.
 *
 * Edit forms keep the saved value so an untouched department can be submitted as-is, but the picker
 * can only label values present in its data; without the node the field would render empty.
 */
export function withOriginalDept(
  nodes: DeptResp[],
  value: string | number | null | undefined,
  label: string
): DeptResp[] {
  if (value === null || value === undefined || value === '' || value === 0 || value === '0') {
    return nodes
  }

  if (findDept(nodes, String(value))) {
    return nodes
  }

  return [
    ...nodes,
    {
      id: value,
      parentId: 0,
      name: label,
      navigationOnly: true
    }
  ]
}

/** Transforms a department tree into generic tree-select nodes. */
export function toDeptNodeData(nodes: DeptResp[], disabledIds?: ReadonlySet<string>): TreeNodeData<DeptResp>[] {
  return nodes.map(node => {
    const id = String(node.id)

    return {
      id,
      parentId: node.parentId ? String(node.parentId) : null,
      label: node.name,
      icon: Building2,
      disabled: disabledIds?.has(id) || node.navigationOnly || undefined,
      data: node,
      children: node.children && node.children.length > 0 ? toDeptNodeData(node.children, disabledIds) : undefined
    }
  })
}
