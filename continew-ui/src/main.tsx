import { QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from '@tanstack/react-router'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'

import { hydrateSession } from './lib/auth-session'
import { useI18n } from './lib/i18n'
import { initializeLocale } from './lib/i18n/locale'
import { queryClient } from './lib/query-client'
import { getRouter } from './router'
import '@/styles/globals.css'

function DocumentDescription() {
  const { t } = useI18n()
  return <meta name="description" content={t('shell.metaDescription')} />
}

initializeLocale()
hydrateSession()

const router = getRouter()

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <DocumentDescription />
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  </StrictMode>
)
