import { api, apiBlob, apiUpload, type Role } from './client'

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

/** 1 dòng trang Dòng tiền; productName / packageName / quantity chỉ có với dòng gắn đơn. */
export interface CashflowItem {
  id: number
  type: TxType
  amount: Money
  balanceAfter: Money
  reason: string
  orderId: number | null
  productName: string | null
  packageName: string | null
  quantity: number | null
  createdAt: string
}

export interface CashflowFilter {
  from: string
  to: string
  type: TxType | ''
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
  senderName: string | null
  senderBank: string | null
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
  /** Lúc admin cập nhật ảnh QR; null = chưa có ảnh. */
  qrVersion: string | null
  /** Lưu ý nạp tiền admin tự viết; rỗng = không có. */
  notice: string
}

/** Đầu trang Ví: hạng, tổng đã nạp (yêu cầu đã duyệt), tên / ngân hàng chuyển đã lưu. */
export interface WalletSummary {
  tier: Tier
  totalTopup: Money
  senderName: string | null
  senderBank: string | null
}

export interface NewTopup {
  amount: string
  senderName: string
  senderBank: string
  remember: boolean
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
  apiAllowed: boolean
  apiKeyHint: string | null
}

export interface BankInfo {
  bankName: string
  accountNumber: string
  accountName: string
  notice: string
}

export interface BankSettings extends BankInfo {
  qrVersion: string | null
}

export const authApi = {
  login: (identifier: string, password: string) =>
    api<SessionResponse>('POST', '/api/auth/login', { body: { identifier, password } }),
  register: (username: string, email: string, password: string) =>
    api<SessionResponse>('POST', '/api/auth/register', { body: { username, email, password } }),
  changePassword: (currentPassword: string, newPassword: string) =>
    api<SessionResponse>('POST', '/api/me/password', { body: { currentPassword, newPassword } }),
}

/** Gói yêu thích + giới hạn theo số dư ví: freeSlots + làm_tròn_xuống(số dư / amountPerSlot). */
export interface FavoritesView {
  packageIds: number[]
  limit: number
  amountPerSlot: string
  freeSlots: number
}

export type LoginKind = 'LOGIN' | 'REGISTER' | 'ACCESS'

/** Một lần đăng nhập thành công (hoặc đăng ký) của chính khách. */
export interface MyLogin {
  id: number
  kind: LoginKind
  ip: string | null
  device: string
  createdAt: string
}

export interface AdminLogin extends MyLogin {
  userId: number
  username: string
  userAgent: string | null
}

export const meApi = {
  logins: (page: number) => api<Page<MyLogin>>('GET', '/api/me/logins', { query: { page, size: 20 } }),
  profile: () => api<Profile>('GET', '/api/me'),
  favorites: () => api<FavoritesView>('GET', '/api/me/favorites'),
  addFavorite: (packageId: number) => api<void>('PUT', `/api/me/favorites/${packageId}`),
  removeFavorite: (packageId: number) => api<void>('DELETE', `/api/me/favorites/${packageId}`),
  updateProfile: (email: string) => api<Profile>('PUT', '/api/me', { body: { email } }),
  balance: () => api<{ balance: Money }>('GET', '/api/me/wallet'),
  cashflow: (page: number, f: CashflowFilter) => api<Page<CashflowItem>>('GET', '/api/me/cashflow', { query: { page, size: 20, ...f } }),
  cashflowTotal: (f: CashflowFilter) => api<{ credit: Money; debit: Money }>('GET', '/api/me/cashflow/total', { query: { ...f } }),
  walletSummary: () => api<WalletSummary>('GET', '/api/me/wallet/summary'),
  /** from / to: ngày YYYY-MM-DD (giờ Việt Nam), tính cả 2 đầu; rỗng = không giới hạn. */
  topups: (page: number, from = '', to = '') => api<Page<Topup>>('GET', '/api/me/topups', { query: { page, size: 10, from, to } }),
  topupTotal: (from = '', to = '') => api<{ approvedTotal: Money }>('GET', '/api/me/topups/total', { query: { from, to } }),
  createTopup: (t: NewTopup) => api<Topup>('POST', '/api/me/topups', { body: t }),
  topupInfo: () => api<TopupInfo>('GET', '/api/topup-info'),
  /** Ảnh QR tài khoản nhận tiền (cần đăng nhập) → object URL; chưa có ảnh → null. */
  topupQr: (version: string) => apiBlob(`/api/topup-qr?v=${encodeURIComponent(version)}`),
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
  /** q: tên đăng nhập (chứa) hoặc IP (bắt đầu bằng); rỗng = tất cả. */
  logins: (q: string, page: number) => api<Page<AdminLogin>>('GET', '/api/admin/logins', { query: { q: q || undefined, page, size: 30 } }),
  users: (f: UserFilter) => api<Page<AdminUser>>('GET', '/api/admin/users', { query: { ...f, size: 20 } }),
  lock: (id: number, reason: string) => api<void>('POST', `/api/admin/users/${id}/lock`, { body: { reason } }),
  unlock: (id: number, reason: string) => api<void>('POST', `/api/admin/users/${id}/unlock`, { body: { reason } }),
  adjust: (id: number, direction: 'CREDIT' | 'DEBIT', amount: string, reason: string) =>
    api<WalletTx>('POST', `/api/admin/users/${id}/adjust`, { body: { direction, amount, reason } }),
  topups: (f: TopupFilter) => api<Page<AdminTopup>>('GET', '/api/admin/topups', { query: { ...f, size: 20 } }),
  approveTopup: (id: number, note: string) => api<Topup>('POST', `/api/admin/topups/${id}/approve`, { body: { note } }),
  rejectTopup: (id: number, reason: string) => api<Topup>('POST', `/api/admin/topups/${id}/reject`, { body: { reason } }),
  bank: () => api<BankSettings>('GET', '/api/admin/settings/bank'),
  updateBank: (b: BankInfo) => api<BankSettings>('PUT', '/api/admin/settings/bank', { body: b }),
  uploadQr: (file: File) => apiUpload<{ qrVersion: string }>('PUT', '/api/admin/settings/bank/qr', file),
  deleteQr: () => api<{ qrVersion: null }>('DELETE', '/api/admin/settings/bank/qr'),
  setTier: (id: number, tier: Tier, reason: string) => api<void>('PUT', `/api/admin/users/${id}/tier`, { body: { tier, reason } }),
}

// ---- Đối tác + danh mục (CP2) ----

export type RunOutcome = 'OK' | 'FAILED' | 'EMPTY'

export interface CatalogRunInfo {
  id: number
  trigger: 'SCHEDULED' | 'MANUAL'
  outcome: RunOutcome
  startedAt: string | null
  finishedAt: string | null
  serviceCount: number
  removedCount: number
  stoppedCount: number
  error: string | null
}

export interface PartnerStatus {
  enabled: boolean
  keyConfigured: boolean
  balance: string | null
  currency: string | null
  balanceAt: string | null
  lastError: string | null
  lastErrorAt: string | null
  lastRun: CatalogRunInfo | null
  lastOkRun: CatalogRunInfo | null
  servicesPresent: number
  ratePer: number
}

/**
 * rate / at / source / stale: tỷ giá Vietcombank. costRate: tỷ giá đang dùng tính giá vốn (lần nạp smm17 gần nhất,
 * hoặc Vietcombank × 1,01 khi chưa ghi lần nạp). balanceRate: tỷ giá quy số dư / chi phí đơn ra VNĐ.
 */
export interface ExchangeRate {
  currency: string
  rate: string | null
  costRate: string | null
  at: string | null
  source: string | null
  lastError: string | null
  stale: boolean
  costSource: 'TOPUP' | 'BANK' | null
  balanceRate: string | null
  topupRate: string | null
  topupAt: string | null
  /** % lệch của tỷ giá lần nạp so với Vietcombank, có dấu. */
  deviationPercent: string | null
}

export interface PartnerTopup {
  id: number
  vndAmount: string
  usdAmount: string
  rate: string
  note: string
  createdBy: string | null
  createdAt: string
}

export interface PartnerTopupResult {
  topup: PartnerTopup
  deviationPercent: string | null
  stoppedPackages: number
  exchangeRate: ExchangeRate
}

export interface PartnerServiceRow {
  serviceId: string
  name: string
  type: string
  category: string
  rate: string
  costPerUnit: string | null
  estimatedPrice: string | null
  min: number
  max: number
  refill: boolean
  present: boolean
  sellable: boolean
  importedCount: number
  lastSeenAt: string
}

export interface ServiceFilter {
  q?: string
  category?: string
  type?: string
  refill?: boolean
  present?: boolean
  margin?: string
  page: number
}

export interface ImportResult {
  imported: { serviceId: string; productId: number; packageId: number; unitPrice: string }[]
  skipped: { serviceId: string; reason: string }[]
}

export interface Category {
  id: number
  platform: string
  name: string
  sortOrder: number
  visible: boolean
}

export type PackageStatus = 'HIDDEN' | 'ACTIVE' | 'STOPPED'

export interface AdminPackage {
  id: number
  name: string
  status: PackageStatus
  stopReason: string | null
  unitPrice: string
  tierPrices: Partial<Record<Tier, string>>
  lowestPrice: string
  costPerUnit: string | null
  marginPercent: string | null
  minQty: number
  maxQty: number
  refillEnabled: boolean
  sortOrder: number
  partnerServiceId: string
  partnerType: string
  partnerName: string | null
  partnerRate: string | null
  partnerPresent: boolean | null
  partnerMin: number | null
  partnerMax: number | null
  productId: number
  productName: string
  productDescription: string | null
  productVisible: boolean
  categoryId: number
  categoryName: string
  platform: string
}

export interface PackageFilter {
  status?: PackageStatus
  categoryId?: number
  q?: string
  page: number
}

export interface PackageInput {
  name: string
  unitPrice: string
  minQty: number
  maxQty: number
  sortOrder: number
  tierPrices: Partial<Record<Tier, string>>
}

/** Mã tin Telegram "đơn mới" (mức INFO nhưng vẫn gửi Telegram). */
export const ORDER_NEW_CODE = 'order_new'
export type AlertKind = 'ALL' | 'ORDERS' | 'OTHERS'

export interface AlertItem {
  id: number
  level: 'INFO' | 'WARN' | 'CRITICAL'
  code: string
  message: string
  createdAt: string
  sent: boolean
}

export const partnerApi = {
  status: () => api<PartnerStatus>('GET', '/api/admin/partner'),
  exchangeRate: () => api<ExchangeRate>('GET', '/api/admin/partner/exchange-rate'),
  refreshRate: () => api<ExchangeRate>('POST', '/api/admin/partner/exchange-rate/refresh'),
  setRate: (rate: string, reason: string) => api<ExchangeRate>('POST', '/api/admin/partner/exchange-rate', { body: { rate, reason } }),
  topups: (page: number) => api<Page<PartnerTopup>>('GET', '/api/admin/partner/topups', { query: { page } }),
  /** Ghi 1 lần nạp smm17: số VNĐ đã trả, số USD nhận được (chuỗi thập phân dấu chấm), ghi chú bắt buộc. */
  recordTopup: (vndAmount: string, usdAmount: string, note: string) =>
    api<PartnerTopupResult>('POST', '/api/admin/partner/topups', { body: { vndAmount, usdAmount, note } }),
  check: () => api<PartnerStatus>('POST', '/api/admin/partner/check'),
  refresh: () => api<CatalogRunInfo>('POST', '/api/admin/partner/catalog/refresh'),
  services: (f: ServiceFilter) => api<Page<PartnerServiceRow>>('GET', '/api/admin/partner/services', { query: { ...f, size: 50 } }),
  categories: () => api<string[]>('GET', '/api/admin/partner/services/categories'),
  /** unitPrices: giá bán MỖI LƯỢT admin sửa tay theo mã dịch vụ; dịch vụ không có trong map dùng giá theo % lãi. */
  importServices: (serviceIds: string[], categoryId: number, marginPercent: string, allowDuplicate: boolean, unitPrices: Record<string, string> = {}) =>
    api<ImportResult>('POST', '/api/admin/partner/services/import', { body: { serviceIds, categoryId, marginPercent, allowDuplicate, unitPrices } }),
  /** kind: OTHERS = ẩn tin đơn mới, ORDERS = chỉ tin đơn mới, ALL = tất cả. */
  alerts: (page: number, kind: AlertKind = 'ALL') => api<Page<AlertItem>>('GET', '/api/admin/alerts', { query: { page, size: 30, kind } }),
}

export const catalogApi = {
  categories: () => api<Category[]>('GET', '/api/admin/catalog/categories'),
  createCategory: (c: Omit<Category, 'id'>) => api<Category>('POST', '/api/admin/catalog/categories', { body: c }),
  updateCategory: (id: number, c: Omit<Category, 'id'>) => api<Category>('PUT', `/api/admin/catalog/categories/${id}`, { body: c }),
  deleteCategory: (id: number) => api<void>('DELETE', `/api/admin/catalog/categories/${id}`),
  packages: (f: PackageFilter) => api<Page<AdminPackage>>('GET', '/api/admin/catalog/packages', { query: { ...f, size: 20 } }),
  updatePackage: (id: number, p: PackageInput) => api<AdminPackage>('PUT', `/api/admin/catalog/packages/${id}`, { body: p }),
  activate: (id: number) => api<AdminPackage>('POST', `/api/admin/catalog/packages/${id}/activate`),
  hide: (id: number) => api<AdminPackage>('POST', `/api/admin/catalog/packages/${id}/hide`),
  updateProduct: (id: number, p: { categoryId: number; name: string; description: string; visible: boolean }) =>
    api<void>('PUT', `/api/admin/catalog/products/${id}`, { body: p }),
}

// ---- Đơn hàng (CP3) ----

export type OrderStatus = 'QUEUED' | 'PROCESSING' | 'COMPLETED' | 'PARTIAL' | 'CANCELED' | 'REJECTED' | 'NEEDS_REVIEW'
export type SubmissionState = 'QUEUED' | 'SENDING' | 'RETRY_WAIT' | 'SENT' | 'REJECTED' | 'UNKNOWN'

export interface ShopPackage {
  id: number
  name: string
  unitPrice: string
  minQty: number
  maxQty: number
  refill: boolean
  customComments: boolean
}

export interface ShopProduct {
  id: number
  name: string
  description: string | null
  packages: ShopPackage[]
}

export interface ShopCategory {
  id: number
  platform: string
  name: string
  products: ShopProduct[]
}

export interface Quote {
  packageId: number
  unitPrice: string
  quantity: number
  total: string
}

export type RefillState = 'REQUESTED' | 'SUBMITTED' | 'REJECTED' | 'FAILED'

export interface RefillView {
  state: RefillState
  partnerStatus: string | null
  error: string | null
  createdAt: string
}

export interface CustomerOrder {
  id: number
  productName: string
  packageName: string
  link: string
  quantity: number
  unitPrice: string
  total: string
  status: OrderStatus
  refunded: string | null
  startCount: number | null
  remains: number | null
  note: string | null
  comments: string | null
  refillSupported: boolean
  refillAvailable: boolean
  refillAvailableAt: string | null
  lastRefill: RefillView | null
  createdAt: string
  updatedAt: string
}

export interface AdminOrder {
  id: number
  userId: number
  username: string
  productName: string
  packageName: string
  partnerServiceId: string | null
  link: string
  quantity: number
  unitPrice: string
  total: string
  status: OrderStatus
  note: string | null
  partnerCharge: string | null
  startCount: number | null
  remains: number | null
  submissionState: SubmissionState | null
  partnerOrderId: string | null
  attempts: number
  maxAttempts: number
  nextAttemptAt: string | null
  lastError: string | null
  syncFailures: number
  lastSyncedAt: string | null
  refunded: string | null
  refundKind: 'FULL' | 'PARTIAL' | null
  comments: string | null
  refillState: RefillState | null
  refillPartnerStatus: string | null
  createdAt: string
  updatedAt: string
}

export interface OrderFilter {
  status?: OrderStatus
  q?: string
  page: number
}

export const shopApi = {
  services: () => api<ShopCategory[]>('GET', '/api/services'),
  quote: (packageId: number, quantity: number | null, comments: string | null) =>
    api<Quote>('POST', '/api/orders/quote', { body: { packageId, quantity, comments } }),
  place: (packageId: number, link: string, quantity: number | null, note: string, comments: string | null) =>
    api<CustomerOrder>('POST', '/api/orders', { body: { packageId, link, quantity, note: note || null, comments } }),
  orders: (page: number) => api<Page<CustomerOrder>>('GET', '/api/orders', { query: { page, size: 20 } }),
  order: (id: number) => api<CustomerOrder>('GET', `/api/orders/${id}`),
  refill: (id: number) => api<CustomerOrder>('POST', `/api/orders/${id}/refill`),
}

export const adminOrderApi = {
  list: (f: OrderFilter) => api<Page<AdminOrder>>('GET', '/api/admin/orders', { query: { ...f, size: 20 } }),
  needsReviewCount: () => api<{ count: number }>('GET', '/api/admin/orders/needs-review-count'),
  refund: (id: number, reason: string) => api<void>('POST', `/api/admin/orders/${id}/review/refund`, { body: { reason } }),
  retry: (id: number, reason: string) => api<void>('POST', `/api/admin/orders/${id}/review/retry`, { body: { reason } }),
  attach: (id: number, partnerOrderId: string, reason: string) =>
    api<{ partnerStatus: string }>('POST', `/api/admin/orders/${id}/review/attach`, { body: { partnerOrderId, reason } }),
}

export interface AdminRefill {
  id: number
  orderId: number
  userId: number
  username: string
  state: RefillState
  partnerRefillId: string | null
  partnerStatus: string | null
  error: string | null
  createdAt: string
  lastSyncedAt: string | null
}

export const adminRefillApi = {
  list: (state: RefillState | undefined, page: number) =>
    api<Page<AdminRefill>>('GET', '/api/admin/refills', { query: { state, page, size: 20 } }),
}

// ---- Hỗ trợ ----

export type SupportState = 'OPEN' | 'RESOLVED'

export interface SupportRequestView {
  state: SupportState
  message: string
  reply: string | null
  createdAt: string
  resolvedAt: string | null
}

export interface SupportOrder {
  packageId: number
  orderId: number
  productName: string
  status: OrderStatus
  refunded: string | null
  request: SupportRequestView | null
  createdAt: string
}

export interface SupportRow {
  id: number
  orderId: number
  packageId: number
  username: string
  productName: string
  link: string
  orderStatus: OrderStatus
  state: SupportState
  message: string
  reply: string | null
  createdAt: string
  resolvedAt: string | null
  partnerServiceId: string | null
  partnerOrderId: string | null
  partnerStatus: string | null
  partnerStatusAt: string | null
  lastSyncedAt: string | null
  submissionState: SubmissionState | null
  lastError: string | null
}

export const supportApi = {
  orders: (page: number) => api<Page<SupportOrder>>('GET', '/api/support/orders', { query: { page, size: 20 } }),
  create: (orderId: number, message: string) => api<SupportRequestView>('POST', `/api/support/orders/${orderId}`, { body: { message } }),
}

export const adminSupportApi = {
  list: (state: SupportState | undefined, page: number) =>
    api<Page<SupportRow>>('GET', '/api/admin/support', { query: { state, page, size: 20 } }),
  resolve: (id: number, reply: string) => api<void>('POST', `/api/admin/support/${id}/resolve`, { body: { reply } }),
}

// ---- Tổng quan, cài đặt, thông tin website (CP5) ----

export interface DashboardDay {
  date: string
  orders: number
  revenue: Money
  topups: Money
  partnerCharge: string
}

export interface Dashboard {
  revenueToday: Money
  revenue7d: Money
  ordersToday: number
  needsReview: number
  pendingTopups: number
  partnerBalance: string | null
  partnerBalanceAt: string | null
  activePackages: number
  stoppedPackages: number
  pendingAlerts: number
  days: DashboardDay[]
}

export interface SiteInfo {
  name: string
  phone: string
  zalo: string
  email: string
  supportUrl: string
}

export interface SiteSettings {
  siteName: string
  contactPhone: string
  contactZalo: string
  contactEmail: string
  supportUrl: string
  balanceWarnThreshold: string
  balanceStopThreshold: string
  balanceMaxAgeMinutes: number
  topupMin: string
  topupMax: string
  defaultMarginPercent: string
  favoriteAmountPerSlot: string
  favoriteFreeSlots: number
}

// ---- API bán lại ----

export interface ApiKeyView {
  enabled: boolean
  allowed: boolean
  hint: string | null
  createdAt: string | null
}

export const apiKeyApi = {
  view: () => api<ApiKeyView>('GET', '/api/me/api-key'),
  generate: () => api<{ key: string }>('POST', '/api/me/api-key'),
  revoke: () => api<void>('DELETE', '/api/me/api-key'),
}

export const adminResellerApi = {
  get: () => api<{ enabled: boolean }>('GET', '/api/admin/reseller'),
  set: (value: boolean, reason: string) => api<{ enabled: boolean }>('PUT', '/api/admin/reseller', { body: { value, reason } }),
  access: (id: number, value: boolean, reason: string) => api<void>('PUT', `/api/admin/reseller/users/${id}/access`, { body: { value, reason } }),
  revokeKey: (id: number, reason: string) => api<void>('POST', `/api/admin/reseller/users/${id}/revoke-key`, { body: { reason } }),
}

export const siteApi = {
  info: () => api<SiteInfo>('GET', '/api/site'),
}

export const opsApi = {
  dashboard: (days: number) => api<Dashboard>('GET', '/api/admin/dashboard', { query: { days } }),
  settings: () => api<{ settings: SiteSettings; telegramConfigured: boolean }>('GET', '/api/admin/settings'),
  updateSettings: (s: SiteSettings) => api<{ settings: SiteSettings; telegramConfigured: boolean }>('PUT', '/api/admin/settings', { body: s }),
  telegramTest: () => api<{ ok: boolean; error?: string }>('POST', '/api/admin/settings/telegram-test'),
}
