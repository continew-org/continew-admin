import type { useNavigate } from '@tanstack/react-router'

type Navigate = ReturnType<typeof useNavigate>

interface EndSessionOptions {
  clearAuthSession: () => void
  resetTabs: () => void
  navigate: Navigate
  redirect?: string
}

export function endSession({ clearAuthSession, resetTabs, navigate, redirect }: EndSessionOptions) {
  clearAuthSession()
  resetTabs()
  return redirect
    ? navigate({ to: '/auth/login', search: { redirect }, replace: true })
    : navigate({ to: '/auth/login', replace: true })
}
