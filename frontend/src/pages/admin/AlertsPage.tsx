import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { partnerApi } from '../../api/endpoints'
import { Card, Empty, ErrorNote, PageTitle, Pagination, Status } from '../../components/ui'
import { td, th } from '../../components/table'
import { formatDate } from '../../lib/format'
import { alertLevel } from '../../lib/labels'

export function AlertsPage() {
  const [page, setPage] = useState(0)
  const list = useQuery({ queryKey: ['admin', 'alerts', page], queryFn: () => partnerApi.alerts(page), refetchInterval: 60_000 })
  return (
    <>
      <PageTitle sub="Mức Cảnh báo và Nghiêm trọng được gửi Telegram khi máy chủ đã cấu hình bot">Cảnh báo</PageTitle>
      <Card>
        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Chưa có cảnh báo</Empty> : null}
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
                        <Status tone={alertLevel[a.level].tone}>{alertLevel[a.level].label}</Status>
                      </td>
                      <td className={td}>{a.message}</td>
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
