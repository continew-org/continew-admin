import { ShieldCheck } from 'lucide-react'

import { FlagBadge, TypeBadge, type TypeTone } from '@/components/data-badge'
import { DATA_SCOPE_MAP, type DataScope } from '@/lib/api/role'

const DATA_SCOPE_TONES: Record<DataScope, TypeTone> = {
  1: 'blue',
  2: 'teal',
  3: 'teal',
  4: 'neutral',
  5: 'violet'
}

export function DataScopeBadge({ scope }: { scope: DataScope }) {
  return <TypeBadge tone={DATA_SCOPE_TONES[scope]} label={DATA_SCOPE_MAP[scope]} />
}

export function BuiltInBadge() {
  return <FlagBadge active activeLabel="内置" icon={<ShieldCheck className="size-3" />} />
}
