import { ShieldCheck } from 'lucide-react'

import { FlagBadge, TypeBadge, type TypeTone } from '@/components/data-badge'
import { DATA_SCOPE_KEYS, type DataScope } from '@/lib/api/role'
import { useI18n } from '@/lib/i18n'

const DATA_SCOPE_TONES: Record<DataScope, TypeTone> = {
  1: 'blue',
  2: 'teal',
  3: 'teal',
  4: 'neutral',
  5: 'violet'
}

export function DataScopeBadge({ scope }: { scope: DataScope }) {
  const { t } = useI18n()
  return <TypeBadge tone={DATA_SCOPE_TONES[scope]} label={t(DATA_SCOPE_KEYS[scope])} />
}

export function BuiltInBadge() {
  const { t } = useI18n()
  return <FlagBadge active activeLabel={t('crud.builtIn')} icon={<ShieldCheck className="size-3" />} />
}
