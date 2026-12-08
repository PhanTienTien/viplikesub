import { useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminOrderApi, partnerApi, type AdminOrder, type ExchangeRate, type OrderStatus } from '../../api/endpoints'
import { Button, Card, ConfirmDialog, Empty, ErrorNote, Field, PageTitle, Pagination, Select, Status } from '../../components/ui'
import { td, tdNum, th } from '../../components/table'
import { formatDate, formatUnitPrice, formatVnd } from '../../lib/format'
import { orderStatus, refillState, submissionState } from '../../lib/labels'

type Action = { kind: 'refund' | 'retry' | 'attach'; order: AdminOrder }

/**
 * Giá vốn của đơn quy ra VNĐ (chuỗi, 2 số lẻ) hoặc null nếu chưa đủ dữ liệu.
 * `charge` là số đối tác báo theo tiền tệ của tài khoản đối tác; USD quy đổi theo tỷ giá HIỆN TẠI (không phải tỷ giá
 * lúc đặt đơn) nên chỉ là ước tính để admin theo dõi, không dùng cho bất kỳ phép tính tiền nào.
 */
function chargeVnd(charge: string | null, fx: ExchangeRate | undefined): string | null {
  if (!charge || !fx) return null
  const c = Number(charge)
  if (!Number.isFinite(c)) return null
  if (fx.currency === 'VND') return c.toFixed(2)
  // Theo lần nạp smm17 gần nhất nếu có (số tiền thật), không thì Vietcombank.
  const rate = fx.balanceRate === null ? NaN : Number(fx.balanceRate)
  return Number.isFinite(rate) && rate > 0 ? (c * rate).toFixed(2) : null
}

/** Lãi ước tính = tiền khách trả (trừ phần đã hoàn) − giá vốn quy ra VNĐ. */
function profitVnd(o: AdminOrder, costVnd: string | null): string | null {
  if (costVnd === null) return null
  const paid = Number(o.total) - Number(o.refunded ?? '0')
  const p = paid - Number(costVnd)
  if (!Number.isFinite(p)) return null
  const r = p.toFixed(2)
  return Number(r) === 0 ? '0.00' : r
}

function PartnerCharge({ order, fx }: { order: AdminOrder; fx: ExchangeRate | undefined }) {
  if (!order.partnerCharge) return <span className="text-stone-400">—</span>
  const usd = fx?.currency !== 'VND'
  const cost = chargeVnd(order.partnerCharge, fx)
  const profit = profitVnd(order, cost)
  return (
    <>
      <span data-testid="partner-charge">
        {usd ? `${order.partnerCharge.replace('.', ',')} ${fx?.currency ?? ''}`.trim() : formatVnd(order.partnerCharge)}
      </span>
      {usd && cost !== null ? (
        <p className="text-xs text-stone-500" title="Ước tính theo tỷ giá hiện tại, tỷ giá lúc đặt đơn có thể khác">
          ≈ {formatVnd(cost)}
        </p>
      ) : null}
      {profit !== null ? (
        <p
          data-testid="order-profit"
          className={`text-xs ${profit.startsWith('-') ? 'text-red-700' : 'text-emerald-700'}`}
          title={usd ? 'Lãi ước tính theo tỷ giá hiện tại' : 'Lãi = tiền khách trả (trừ phần hoàn) − giá vốn'}
        >
          lãi {formatVnd(profit, { sign: true })}
        </p>
      ) : null}
    </>
  )
}

export function AdminOrdersPage() {
  const qc = useQueryClient()
  const [params, setParams] = useSearchParams()
  const status = (params.get('status') ?? '') as OrderStatus | ''
  const [qInput, setQInput] = useState('')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [action, setAction] = useState<Action | null>(null)
  const [partnerOrderId, setPartnerOrderId] = useState('')

  const filter = { status: status || undefined, q: q || undefined, page }
  const list = useQuery({ queryKey: ['admin', 'orders', filter], queryFn: () => adminOrderApi.list(filter), refetchInterval: 20_000 })
  const fx = useQuery({ queryKey: ['admin', 'exchange-rate'], queryFn: partnerApi.exchangeRate })

  const run = useMutation({
    mutationFn: ({ a, reason }: { a: Action; reason: string }) => {
      if (a.kind === 'refund') return adminOrderApi.refund(a.order.id, reason)
      if (a.kind === 'retry') return adminOrderApi.retry(a.order.id, reason)
      return adminOrderApi.attach(a.order.id, partnerOrderId.trim(), reason).then(() => undefined)
    },
    onSuccess: () => {
      setAction(null)
      qc.invalidateQueries({ queryKey: ['admin'] })
    },
    onError: () => qc.invalidateQueries({ queryKey: ['admin', 'orders'] }),
  })

  const search = (e: FormEvent) => {
    e.preventDefault()
    setPage(0)
    setQ(qInput.trim())
  }
  const open = (a: Action) => {
    run.reset()
    setPartnerOrderId('')
    setAction(a)
  }

  const reviewMode = status === 'NEEDS_REVIEW'
  return (
    <>
      <PageTitle sub={reviewMode ? 'Kiểm tra từng đơn trên trang đối tác trước khi xử lý. Mọi thao tác cần lý do và được ghi lịch sử.' : 'Đơn đã gửi không huỷ được và không đổi trạng thái tay được'}>
        {reviewMode ? 'Đơn cần kiểm tra' : 'Đơn hàng'}
      </PageTitle>
      <Card>
        <form onSubmit={search} className="mb-4 flex flex-wrap items-end gap-3">
          <Field label="Mã đơn / link / tên đăng nhập" value={qInput} onChange={(e) => setQInput(e.target.value)} className="w-64" />
          <Select
            label="Trạng thái"
            value={status}
            onChange={(v) => {
              setPage(0)
              setParams(v ? { status: v } : {})
            }}
          >
            <option value="">Tất cả</option>
            {(Object.keys(orderStatus) as OrderStatus[]).map((s) => (
              <option key={s} value={s}>
                {orderStatus[s].label}
              </option>
            ))}
          </Select>
          <Button type="submit" variant="secondary">
            Lọc
          </Button>
        </form>

        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Không có đơn phù hợp</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Đơn</th>
                    <th className={th}>Khách</th>
                    <th className={th}>Dịch vụ</th>
                    <th className={`${th} text-right`}>Số lượng</th>
                    <th className={`${th} text-right`}>Tiền</th>
                    <th className={`${th} text-right`}>Giá vốn</th>
                    <th className={th}>Trạng thái</th>
                    <th className={th}>Gửi đối tác</th>
                    <th className={th}>
                      <span className="sr-only">Thao tác</span>
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {list.data.items.map((o) => (
                    <tr key={o.id} data-testid={`admin-order-${o.id}`}>
                      <td className={`${td} whitespace-nowrap tabular-nums`}>
                        #{o.id}
                        <p className="text-xs text-stone-500">{formatDate(o.createdAt)}</p>
                      </td>
                      <td className={td}>{o.username}</td>
                      <td className={`${td} max-w-64`}>
                        <p>{o.packageName}</p>
                        <p className="truncate text-xs text-stone-500" title={o.link}>
                          {o.link}
                        </p>
                        {o.note ? <p className="text-xs text-stone-500">Ghi chú khách: {o.note}</p> : null}
                        {o.comments ? (
                          <details className="text-xs text-stone-600">
                            <summary className="cursor-pointer">Bình luận gửi đi ({o.quantity})</summary>
                            <p className="whitespace-pre-line">{o.comments}</p>
                          </details>
                        ) : null}
                        {o.refillState ? (
                          <p className="text-xs text-stone-500">
                            Bảo hành: {refillState[o.refillState].label}
                            {o.refillPartnerStatus ? ` (${o.refillPartnerStatus})` : ''}
                          </p>
                        ) : null}
                      </td>
                      <td className={tdNum}>
                        {o.quantity.toLocaleString('vi-VN')}
                        <p className="text-xs text-stone-500" data-testid="start-count">
                          ban đầu {o.startCount !== null ? o.startCount.toLocaleString('vi-VN') : '—'}
                        </p>
                        {o.remains !== null ? <p className="text-xs text-stone-500">còn {o.remains.toLocaleString('vi-VN')}</p> : null}
                      </td>
                      <td className={tdNum}>
                        {formatVnd(o.total)}
                        <p className="text-xs text-stone-500">{formatUnitPrice(o.unitPrice)}</p>
                        {o.refunded ? <p className="text-xs text-emerald-700">hoàn {formatVnd(o.refunded)}</p> : null}
                      </td>
                      <td className={tdNum}>
                        <PartnerCharge order={o} fx={fx.data} />
                      </td>
                      <td className={td}>
                        <Status tone={orderStatus[o.status].tone}>{orderStatus[o.status].label}</Status>
                      </td>
                      <td className={`${td} max-w-72 text-xs`}>
                        <p>
                          {o.submissionState ? submissionState[o.submissionState] : '—'} · lần {o.attempts}/{o.maxAttempts}
                        </p>
                        <p className="text-stone-500">
                          Dịch vụ {o.partnerServiceId ?? '—'} · mã đối tác {o.partnerOrderId ?? '—'}
                        </p>
                        {o.lastError ? <p className="text-red-700">{o.lastError}</p> : null}
                      </td>
                      <td className={`${td} whitespace-nowrap text-right`}>
                        {o.status === 'NEEDS_REVIEW' ? (
                          <div className="flex flex-col items-end gap-1">
                            <Button size="sm" variant="secondary" onClick={() => open({ kind: 'attach', order: o })}>
                              Gắn mã đối tác
                            </Button>
                            {o.submissionState === 'UNKNOWN' && !o.partnerOrderId ? (
                              <Button size="sm" variant="secondary" onClick={() => open({ kind: 'retry', order: o })}>
                                Cho gửi thêm 1 lần
                              </Button>
                            ) : null}
                            <Button size="sm" variant="danger" onClick={() => open({ kind: 'refund', order: o })}>
                              Hoàn tiền
                            </Button>
                          </div>
                        ) : null}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={setPage} />
          </>
        ) : null}
      </Card>

      <ConfirmDialog
        open={action !== null}
        onClose={() => setAction(null)}
        title={action ? `${dialogTitle(action.kind)} — đơn #${action.order.id}` : ''}
        description={action ? dialogDescription(action) : undefined}
        confirmLabel={action?.kind === 'refund' ? 'Hoàn tiền' : action?.kind === 'retry' ? 'Cho gửi thêm 1 lần' : 'Gắn mã'}
        danger={action?.kind === 'refund'}
        requireReason
        pending={run.isPending}
        error={run.error}
        onConfirm={(reason) => action && run.mutate({ a: action, reason })}
      >
        {action?.kind === 'attach' ? (
          <Field label="Mã đơn trên đối tác" value={partnerOrderId} onChange={(e) => setPartnerOrderId(e.target.value)} autoFocus />
        ) : null}
      </ConfirmDialog>
    </>
  )
}

function dialogTitle(kind: Action['kind']) {
  return kind === 'refund' ? 'Hoàn tiền' : kind === 'retry' ? 'Cho gửi thêm 1 lần' : 'Gắn mã đơn có sẵn'
}

function dialogDescription(a: Action) {
  if (a.kind === 'refund') return `Hoàn ${formatVnd(a.order.total)} vào ví ${a.order.username}. Chỉ làm khi đã chắc chắn đối tác KHÔNG có đơn này (hoặc đã huỷ).`
  if (a.kind === 'retry') return 'Hệ thống gửi lại đúng 1 lần nữa. Chỉ làm khi đã chắc chắn đối tác CHƯA tạo đơn, nếu không sẽ bị trùng đơn và mất tiền 2 lần.'
  return 'Hệ thống hỏi đối tác để xác minh mã này tồn tại rồi tiếp tục theo dõi đơn như bình thường.'
}
