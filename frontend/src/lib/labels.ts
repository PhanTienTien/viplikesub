import type { TopupStatus, TxType, Tier } from '../api/endpoints'

export type Tone = 'neutral' | 'success' | 'warning' | 'danger' | 'info'

export const topupStatus: Record<TopupStatus, { label: string; tone: Tone }> = {
  PENDING: { label: 'Chờ duyệt', tone: 'warning' },
  APPROVED: { label: 'Đã duyệt', tone: 'success' },
  REJECTED: { label: 'Từ chối', tone: 'danger' },
}

export const txType: Record<TxType, string> = {
  TOPUP: 'Nạp tiền',
  ORDER_DEBIT: 'Đặt đơn',
  REFUND: 'Hoàn tiền',
  ADMIN_CREDIT: 'Cộng tiền',
  ADMIN_DEBIT: 'Trừ tiền',
}

export const tierLabel: Record<Tier, string> = {
  REGULAR: 'Thường',
  COLLABORATOR: 'CTV',
  AGENT: 'Đại lý',
}
