import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { ORDER_NEW_CODE, partnerApi, type AlertKind } from '../../api/endpoints'
import { Card, Empty, ErrorNote, PageTitle, Pagination, Select, Status } from '../../components/ui'
import { td, th } from '../../components/table'
import { formatDate } from '../../lib/format'
import { alertLevel } from '../../lib/labels'

export function AlertsPage() {
  const [page, setPage] = useState(0)
  // Mặc định ẩn tin "đơn mới" để cảnh báo thật không bị lấp khi đông đơn.
  const [kind, setKind] = useState<AlertKind>('OTHERS')
  const list = useQuery({ queryKey: ['admin', 'alerts', kind, page], queryFn: () => partnerApi.alerts(page, kind), refetchInterval: 60_000 })
  return (
    <>
      <PageTitle sub="Mức Cảnh báo, Nghiêm trọng và tin đơn mới được gửi Telegram khi máy chủ đã cấu hình bot">Cảnh báo</PageTitle>
      <Card>
        <div className="mb-4 flex flex-wrap items-end gap-3">
          <Select
            label="Hiển thị"
            value={kind}
            onChange={(v) => {
              setPage(0)
              setKind(v as AlertKind)
            }}
          >
            <option value="OTHERS">Cảnh báo (ẩn tin đơn mới)</option>
            <option value="ORDERS">Chỉ tin đơn mới</option>
            <option value="ALL">Tất cả</option>
          </Select>
        </div>
        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>{kind === 'ORDERS' ? 'Chưa có tin đơn mới' : 'Chưa có cảnh báo'}</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Thời gian</th>
                    <th className={th}>Mức</th>
                    <th className={th}>Nội dung</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100" data-testid="alerts">
                  {list.data.items.map((a) => (
                    <tr key={a.id}>
                      <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(a.createdAt)}</td>
                      <td className={`${td} whitespace-nowrap`}>
                        {a.code === ORDER_NEW_CODE ? (
                          <Status tone="neutral">Đơn hàng</Status>
                        ) : (
                          <Status tone={alertLevel[a.level].tone}>{alertLevel[a.level].label}</Status>
                        )}
                      </td>
                      <td className={`${td} whitespace-pre-line`}>{a.message}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={setPage} />
          </>
        ) : null}
      </Card>
    </>
  )
}
