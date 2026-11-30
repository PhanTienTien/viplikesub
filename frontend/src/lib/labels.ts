import type { AlertItem, PackageStatus, RunOutcome, TopupStatus, TxType, Tier } from '../api/endpoints'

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

export const packageStatus: Record<PackageStatus, { label: string; tone: Tone }> = {
  HIDDEN: { label: 'Đang ẩn', tone: 'neutral' },
  ACTIVE: { label: 'Đang bán', tone: 'success' },
  STOPPED: { label: 'Ngừng bán', tone: 'danger' },
}

export const runOutcome: Record<RunOutcome, { label: string; tone: Tone }> = {
  OK: { label: 'Thành công', tone: 'success' },
  FAILED: { label: 'Thất bại', tone: 'danger' },
  EMPTY: { label: 'Danh mục rỗng', tone: 'warning' },
}

export const alertLevel: Record<AlertItem['level'], { label: string; tone: Tone }> = {
  INFO: { label: 'Thông tin', tone: 'info' },
  WARN: { label: 'Cảnh báo', tone: 'warning' },
  CRITICAL: { label: 'Nghiêm trọng', tone: 'danger' },
}

export const TIERS: Tier[] = ['REGULAR', 'COLLABORATOR', 'AGENT']

export const tierLabel: Record<Tier, string> = {
  REGULAR: 'Thường',
  COLLABORATOR: 'CTV',
  AGENT: 'Đại lý',
}
