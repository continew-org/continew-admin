import { createFileRoute, useNavigate } from '@tanstack/react-router'
import { z } from 'zod'

import { RoleList } from './-components/role-list'
import { normalizeRoleTab, ROLE_TABS, type RoleTab } from './-components/role-workbench'

const searchSchema = z.object({
  // The router JSON-parses search values; normalize so both `?id=1` and `?id="1"` work.
  id: z.preprocess(value => (value == null ? undefined : String(value)), z.string().optional()),
  tab: z.enum(ROLE_TABS).optional().catch(undefined)
})

export const Route = createFileRoute('/(main)/(app)/system/role')({
  validateSearch: searchSchema,
  component: RolePage
})

function RolePage() {
  const { id, tab } = Route.useSearch()
  const navigate = useNavigate({ from: Route.fullPath })

  return (
    <RoleList
      selectedId={id ?? null}
      onSelectedIdChange={next =>
        void navigate({ search: previous => ({ ...previous, id: next ?? undefined }), replace: true })
      }
      activeTab={normalizeRoleTab(tab)}
      onTabChange={next => void navigate({ search: previous => ({ ...previous, tab: next }), replace: true })}
    />
  )
}

export type { RoleTab }
