import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { shopApi, type CustomerOrder } from '../api/endpoints'
import { Button, Card, Empty, ErrorNote, PageTitle, Pagination, Status } from '../components/ui'
import { td, tdNum, th } from '../components/table'
import { formatDate, formatUnitPrice, formatVnd } from '../lib/format'
import { orderStatus, refillState } from '../lib/labels'

/** Bảo hành: nút chỉ hiện khi đủ điều kiện; không đụng ví. */
function RefillCell({ order }: { order: CustomerOrder }) {
  const qc = useQueryClient()
  const refill = useMutation({
    mutationFn: () => shopApi.refill(order.id),
    onSettled: () => qc.invalidateQueries({ queryKey: ['shop', 'orders'] }),
  })
  if (!order.refillSupported) return null
  const last = order.lastRefill
  return (
    <div className="mt-1 flex flex-col items-start gap-1" data-testid={`refill-${order.id}`}>
      {last ? (
        <span className="text-xs">
          <Status tone={refillState[last.state].tone}>{refillState[last.state].label}</Status>
          {last.partnerStatus ? <span className="ml-1 text-stone-500">({last.partnerStatus})</span> : null}
          {last.error && (last.state === 'REJECTED' || last.state === 'FAILED') ? <span className="block text-stone-500">{last.error}</span> : null}
        </span>
      ) : null}
      {order.refillAvailable ? (
        <Button size="sm" variant="secondary" disabled={refill.isPending} onClick={() => refill.mutate()}>
          {refill.isPending ? 'Đang gửi…' : 'Bảo hành'}
        </Button>
      ) : order.refillAvailableAt ? (
        <span className="text-xs text-stone-500 tabular-nums">Bảo hành được sau {formatDate(order.refillAvailableAt)}</span>
      ) : null}
      <ErrorNote error={refill.error} />
    </div>
  )
}

export function OrdersPage() {
  const [page, setPage] = useState(0)
  const [params] = useSearchParams()
  // ?ma=123: chỉ xem 1 đơn (VD bấm mã đơn ở trang Dòng tiền).
  const only = /^[1-9][0-9]{0,17}$/.test(params.get('ma') ?? '') ? Number(params.get('ma')) : null
  const q = useQuery({
    queryKey: ['shop', 'orders', only === null ? page : `ma-${only}`],
    queryFn: () => (only === null ? shopApi.orders(page) : shopApi.order(only).then((o) => ({ items: [o], page: 0, size: 1, total: 1 }))),
    refetchInterval: 30_000,
  })
  return (
    <>
      <PageTitle sub="Đơn đã gửi đi không huỷ được. Đơn lỗi hoặc chạy thiếu được hoàn tiền tự động vào ví.">Đơn hàng</PageTitle>
      <Card>
        {only !== null ? (
          <p className="mb-3 flex flex-wrap items-center gap-3 text-sm text-stone-600" data-testid="orders-only">
            Đang xem đơn <span className="font-medium tabular-nums">#{only}</span>
            <Link to="/don-hang" className="font-medium text-accent hover:underline">
              Xem tất cả đơn
            </Link>
          </p>
        ) : null}
        <ErrorNote error={q.error} />
        {q.data && q.data.items.length === 0 ? <Empty>Chưa có đơn nào</Empty> : null}
        {q.data && q.data.items.length > 0 ? (
          <>
            {/* Mobile: dạng thẻ để không mất cột tiền / trạng thái */}
            <ul className="-mx-4 divide-y divide-stone-100 sm:hidden">
              {q.data.items.map((o) => (
                <li key={o.id} className="px-4 py-3" data-testid={`order-card-${o.id}`}>
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-medium">
                        <span className="tabular-nums text-stone-500">#{o.id}</span> {o.productName}
                      </p>
                      <p className="truncate text-xs text-stone-500" title={o.link}>
                        {o.link}
                      </p>
                    </div>
                    <p className="shrink-0 text-right text-sm font-medium tabular-nums">{formatVnd(o.total)}</p>
                  </div>
                  <div className="mt-1 flex flex-wrap items-center justify-between gap-2 text-xs text-stone-500 tabular-nums">
                    <span>
                      {o.quantity.toLocaleString('vi-VN')} × {formatUnitPrice(o.unitPrice)} · {formatDate(o.createdAt)}
                    </span>
                  </div>
                  <div className="mt-1">
                    <Status tone={orderStatus[o.status].tone}>{orderStatus[o.status].label}</Status>
                    {o.refunded && o.refunded !== '0.00' ? <span className="ml-2 text-xs text-emerald-700 tabular-nums">Đã hoàn {formatVnd(o.refunded)}</span> : null}
                    <RefillCell order={o} />
                  </div>
                </li>
              ))}
            </ul>
            <div className="-mx-4 hidden overflow-x-auto sm:block">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Mã</th>
                    <th className={th}>Dịch vụ</th>
                    <th className={`${th} text-right`}>Số lượng</th>
                    <th className={`${th} text-right`}>Thành tiền</th>
                    <th className={th}>Trạng thái</th>
                    <th className={th}>Thời gian</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100" data-testid="orders">
                  {q.data.items.map((o) => (
                    <tr key={o.id} data-testid={`order-row-${o.id}`}>
                      <td className={`${td} tabular-nums`}>#{o.id}</td>
                      <td className={`${td} max-w-72`}>
                        <p>{o.productName}</p>
                        <p className="truncate text-xs text-stone-500" title={o.link}>
                          {o.link}
                        </p>
                        {o.comments ? (
                          <details className="mt-1 text-xs text-stone-600">
                            <summary className="cursor-pointer">Bình luận ({o.quantity})</summary>
                            <p className="mt-1 whitespace-pre-line">{o.comments}</p>
                          </details>
                        ) : null}
                      </td>
                      <td className={tdNum}>
                        {o.quantity.toLocaleString('vi-VN')}
                        {o.remains !== null && o.status !== 'COMPLETED' ? <p className="text-xs text-stone-500">còn {o.remains.toLocaleString('vi-VN')}</p> : null}
                      </td>
                      <td className={tdNum}>
                        {formatVnd(o.total)}
                        <p className="text-xs text-stone-500">{formatUnitPrice(o.unitPrice)} / đơn vị</p>
                      </td>
                      <td className={td}>
                        <Status tone={orderStatus[o.status].tone}>{orderStatus[o.status].label}</Status>
                        {o.refunded && o.refunded !== '0.00' ? <p className="mt-0.5 text-xs text-emerald-700 tabular-nums">Đã hoàn {formatVnd(o.refunded)}</p> : null}
                        <RefillCell order={o} />
                      </td>
                      <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(o.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={q.data.page} size={q.data.size} total={q.data.total} onPage={setPage} />
          </>
        ) : null}
      </Card>
    </>
  )
}
