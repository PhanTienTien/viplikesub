import { createContext, useContext } from 'react'
import type { Session } from '../api/client'

export interface AuthState {
  session: Session | null
  signIn: (s: Session) => void
  signOut: () => void
}

export const AuthContext = createContext<AuthState | null>(null)

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth phải nằm trong AuthProvider')
  return ctx
}
