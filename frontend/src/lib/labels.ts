import type { AlertItem, OrderStatus, RefillState, PackageStatus, RunOutcome, SubmissionState, SupportState, TopupStatus, TxType, Tier } from '../api/endpoints'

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

export const orderStatus: Record<OrderStatus, { label: string; tone: Tone }> = {
  QUEUED: { label: 'Chờ xử lý', tone: 'neutral' },
  PROCESSING: { label: 'Đang chạy', tone: 'info' },
  COMPLETED: { label: 'Hoàn thành', tone: 'success' },
  PARTIAL: { label: 'Hoàn một phần', tone: 'warning' },
  CANCELED: { label: 'Đã huỷ (hoàn tiền)', tone: 'danger' },
  REJECTED: { label: 'Thất bại (hoàn tiền)', tone: 'danger' },
  NEEDS_REVIEW: { label: 'Đang kiểm tra', tone: 'warning' },
}

export const submissionState: Record<SubmissionState, string> = {
  QUEUED: 'Chờ gửi',
  SENDING: 'Đang gửi',
  RETRY_WAIT: 'Chờ gửi lại',
  SENT: 'Đã gửi',
  REJECTED: 'Bị từ chối',
  UNKNOWN: 'Không rõ kết quả',
}

export const supportState: Record<SupportState, { label: string; tone: Tone }> = {
  OPEN: { label: 'Chờ xử lý', tone: 'warning' },
  RESOLVED: { label: 'Đã xử lý', tone: 'success' },
}

export const refillState: Record<RefillState, { label: string; tone: Tone }> = {
  REQUESTED: { label: 'Đang gửi bảo hành', tone: 'neutral' },
  SUBMITTED: { label: 'Đã gửi bảo hành', tone: 'success' },
  REJECTED: { label: 'Bảo hành bị từ chối', tone: 'danger' },
  FAILED: { label: 'Gửi bảo hành lỗi', tone: 'warning' },
}
