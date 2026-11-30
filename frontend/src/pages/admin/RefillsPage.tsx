import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { adminRefillApi, type RefillState } from '../../api/endpoints'
import { Card, Empty, ErrorNote, PageTitle, Pagination, Select, Status } from '../../components/ui'
import { td, th } from '../../components/table'
import { formatDate } from '../../lib/format'
import { refillState } from '../../lib/labels'

export function RefillsPage() {
  const [state, setState] = useState<RefillState | ''>('')
  const [page, setPage] = useState(0)
  const list = useQuery({
    queryKey: ['admin', 'refills', state, page],
    queryFn: () => adminRefillApi.list(state || undefined, page),
    refetchInterval: 30_000,
  })
  return (
    <>
      <PageTitle sub="Yêu cầu bảo hành của khách. Bảo hành không đụng tới ví.">Bảo hành</PageTitle>
      <Card>
        <div className="mb-4 w-56">
          <Select
            label="Trạng thái"
            value={state}
            onChange={(v) => {
              setPage(0)
              setState(v as RefillState | '')
            }}
          >
            <option value="">Tất cả</option>
            {(Object.keys(refillState) as RefillState[]).map((s) => (
              <option key={s} value={s}>
                {refillState[s].label}
              </option>
            ))}
          </Select>
        </div>
        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Chưa có yêu cầu bảo hành</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Thời gian</th>
                    <th className={th}>Đơn</th>
                    <th className={th}>Khách</th>
                    <th className={th}>Trạng thái</th>
                    <th className={th}>Mã bảo hành đối tác</th>
                    <th className={th}>Trạng thái đối tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {list.data.items.map((r) => (
                    <tr key={r.id}>
                      <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(r.createdAt)}</td>
                      <td className={`${td} tabular-nums`}>#{r.orderId}</td>
                      <td className={td}>{r.username}</td>
                      <td className={td}>
                        <Status tone={refillState[r.state].tone}>{refillState[r.state].label}</Status>
                        {r.error ? <p className="text-xs text-stone-500">{r.error}</p> : null}
                      </td>
                      <td className={`${td} tabular-nums`}>{r.partnerRefillId ?? '—'}</td>
                      <td className={td}>
                        {r.partnerStatus ?? '—'}
                        {r.lastSyncedAt ? <p className="text-xs text-stone-500 tabular-nums">{formatDate(r.lastSyncedAt)}</p> : null}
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
    </>
  )
}
