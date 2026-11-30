import { api, type Role } from './client'

/** Tiền luôn là chuỗi thập phân scale 2 từ server, ví dụ "200000.00". Không tính tiền bằng number. */
export type Money = string

export interface Page<T> {
  items: T[]
  page: number
  size: number
  total: number
}

export interface SessionResponse {
  token: string
  userId: number
  username: string
  role: Role
}

export type Tier = 'REGULAR' | 'COLLABORATOR' | 'AGENT'

export interface Profile {
  id: number
  username: string
  email: string
  role: Role
  tier: Tier
  createdAt: string
}

export type TxType = 'TOPUP' | 'ORDER_DEBIT' | 'REFUND' | 'ADMIN_CREDIT' | 'ADMIN_DEBIT'

export interface WalletTx {
  id: number
  type: TxType
  amount: Money
  balanceAfter: Money
  reason: string
  orderId: number | null
  topupId: number | null
  createdAt: string
}

export type TopupStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface Topup {
  id: number
  code: string
  amount: Money
  status: TopupStatus
  note: string | null
  createdAt: string
  reviewedAt: string | null
}

export interface AdminTopup extends Topup {
  userId: number
  username: string
}

export interface TopupInfo {
  bankName: string
  accountNumber: string
  accountName: string
  min: Money
  max: Money
}

export interface AdminUser {
  id: number
  username: string
  email: string
  role: Role
  tier: Tier
  locked: boolean
  balance: Money
  createdAt: string
}

export interface BankInfo {
  bankName: string
  accountNumber: string
  accountName: string
}

export const authApi = {
  login: (identifier: string, password: string) =>
    api<SessionResponse>('POST', '/api/auth/login', { body: { identifier, password } }),
  register: (username: string, email: string, password: string) =>
    api<SessionResponse>('POST', '/api/auth/register', { body: { username, email, password } }),
  changePassword: (currentPassword: string, newPassword: string) =>
    api<SessionResponse>('POST', '/api/me/password', { body: { currentPassword, newPassword } }),
}

export const meApi = {
  profile: () => api<Profile>('GET', '/api/me'),
  updateProfile: (email: string) => api<Profile>('PUT', '/api/me', { body: { email } }),
  balance: () => api<{ balance: Money }>('GET', '/api/me/wallet'),
  transactions: (page: number) => api<Page<WalletTx>>('GET', '/api/me/wallet/transactions', { query: { page, size: 20 } }),
  topups: (page: number) => api<Page<Topup>>('GET', '/api/me/topups', { query: { page, size: 10 } }),
  createTopup: (amount: string) => api<Topup>('POST', '/api/me/topups', { body: { amount } }),
  topupInfo: () => api<TopupInfo>('GET', '/api/topup-info'),
}

export interface UserFilter {
  q?: string
  locked?: boolean
  page: number
}

export interface TopupFilter {
  q?: string
  status?: TopupStatus
  page: number
}

export const adminApi = {
  users: (f: UserFilter) => api<Page<AdminUser>>('GET', '/api/admin/users', { query: { ...f, size: 20 } }),
  lock: (id: number, reason: string) => api<void>('POST', `/api/admin/users/${id}/lock`, { body: { reason } }),
  unlock: (id: number, reason: string) => api<void>('POST', `/api/admin/users/${id}/unlock`, { body: { reason } }),
  adjust: (id: number, direction: 'CREDIT' | 'DEBIT', amount: string, reason: string) =>
    api<WalletTx>('POST', `/api/admin/users/${id}/adjust`, { body: { direction, amount, reason } }),
  topups: (f: TopupFilter) => api<Page<AdminTopup>>('GET', '/api/admin/topups', { query: { ...f, size: 20 } }),
  approveTopup: (id: number, note: string) => api<Topup>('POST', `/api/admin/topups/${id}/approve`, { body: { note } }),
  rejectTopup: (id: number, reason: string) => api<Topup>('POST', `/api/admin/topups/${id}/reject`, { body: { reason } }),
  bank: () => api<BankInfo>('GET', '/api/admin/settings/bank'),
  updateBank: (b: BankInfo) => api<BankInfo>('PUT', '/api/admin/settings/bank', { body: b }),
}
