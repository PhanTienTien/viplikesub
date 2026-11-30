import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { loadSession, saveSession, UNAUTHORIZED_EVENT, type Session } from '../api/client'
import { AuthContext } from './useAuth'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(() => loadSession())
  const queryClient = useQueryClient()

  const signIn = useCallback(
    (s: Session) => {
      saveSession(s)
      queryClient.clear()
      setSession(s)
    },
    [queryClient],
  )

  const signOut = useCallback(() => {
    saveSession(null)
    queryClient.clear()
    setSession(null)
  }, [queryClient])

  useEffect(() => {
    const onUnauthorized = () => {
      queryClient.clear()
      setSession(null)
    }
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized)
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized)
  }, [queryClient])

  const value = useMemo(() => ({ session, signIn, signOut }), [session, signIn, signOut])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
