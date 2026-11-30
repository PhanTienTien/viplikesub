import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { shopApi } from '../api/endpoints'
import { Card, Empty, ErrorNote, PageTitle, Pagination, Status } from '../components/ui'
import { td, tdNum, th } from '../components/table'
import { formatDate, formatUnitPrice, formatVnd } from '../lib/format'
import { orderStatus } from '../lib/labels'

export function OrdersPage() {
  const [page, setPage] = useState(0)
  const q = useQuery({ queryKey: ['shop', 'orders', page], queryFn: () => shopApi.orders(page), refetchInterval: 30_000 })
  return (
    <>
      <PageTitle sub="Đơn đã gửi đi không huỷ được. Đơn lỗi hoặc chạy thiếu được hoàn tiền tự động vào ví.">Đơn hàng</PageTitle>
      <Card>
        <ErrorNote error={q.error} />
        {q.data && q.data.items.length === 0 ? <Empty>Chưa có đơn nào</Empty> : null}
        {q.data && q.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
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
