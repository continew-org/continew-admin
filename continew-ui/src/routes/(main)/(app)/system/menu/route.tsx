import * as React from 'react'

import { createFileRoute, useNavigate } from '@tanstack/react-router'
import { z } from 'zod'

import { MenuList } from './-components/menu-list'

const searchSchema = z.object({
  id: z.string().optional()
})

export const Route = createFileRoute('/(main)/(app)/system/menu')({
  validateSearch: searchSchema,
  component: MenuPage
})

function MenuPage() {
  const { id } = Route.useSearch()
  const navigate = useNavigate({ from: Route.fullPath })

  // Selecting a node rewrites the current history entry instead of stacking one per click.
  const handleSelectedIdChange = React.useCallback(
    (next: string | null) => {
      void navigate({ search: { id: next ?? undefined }, replace: true })
    },
    [navigate]
  )

  return <MenuList selectedId={id ?? null} onSelectedIdChange={handleSelectedIdChange} />
}
