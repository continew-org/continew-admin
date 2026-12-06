import { FolderTree } from 'lucide-react'

import type { TreeNodeData } from '@/components/ui/tree'
import type { CategoryResp } from '@/lib/api/category'

/** Transforms a category tree into generic tree-select nodes. */
export function toCategoryNodeData(
  nodes: CategoryResp[],
  disabledIds?: ReadonlySet<string>
): TreeNodeData<CategoryResp>[] {
  return nodes.map(node => {
    const id = String(node.id)

    return {
      id,
      parentId: node.parentId ? String(node.parentId) : null,
      label: node.name,
      icon: FolderTree,
      disabled: disabledIds?.has(id) || undefined,
      data: node,
      children: node.children && node.children.length > 0 ? toCategoryNodeData(node.children, disabledIds) : undefined
    }
  })
}
