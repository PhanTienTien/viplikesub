import { useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { adminApi } from '../../api/endpoints'
import { Button, Card, Empty, ErrorNote, Field, PageTitle, Pagination, Status } from '../../components/ui'
import { td, th } from '../../components/table'
import { formatDate } from '../../lib/format'

/** Lịch sử đăng nhập của mọi tài khoản. `?q=` lọc theo tên đăng nhập (chứa) hoặc IP (bắt đầu bằng). */
export function LoginHistoryPage() {
  const [params, setParams] = useSearchParams()
  const q = params.get('q') ?? ''
  const [qInput, setQInput] = useState(q)
  const [page, setPage] = useState(0)
  const list = useQuery({ queryKey: ['admin', 'logins', q, page], queryFn: () => adminApi.logins(q, page) })

  const search = (e: FormEvent) => {
    e.preventDefault()
    setPage(0)
    const v = qInput.trim()
    setParams(v ? { q: v } : {})
  }

  return (
    <>
      <PageTitle sub="Ghi lần đăng ký, đăng nhập thành công và lúc đang dùng phiên sẵn có; cùng IP và thiết bị thì cách nhau ít nhất 4 giờ. Lưu 90 ngày.">Lịch sử đăng nhập</PageTitle>
      <Card>
        <form onSubmit={search} className="mb-4 flex flex-wrap items-end gap-3">
          <Field label="Tên đăng nhập hoặc IP" value={qInput} onChange={(e) => setQInput(e.target.value)} className="w-64" />
          <Button type="submit" variant="secondary">
            Tìm
          </Button>
        </form>
        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Chưa có lần đăng nhập nào</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Thời gian</th>
                    <th className={th}>Tài khoản</th>
                    <th className={th}>IP</th>
                    <th className={th}>Thiết bị</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100" data-testid="admin-logins">
                  {list.data.items.map((l) => (
                    <tr key={l.id}>
                      <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(l.createdAt)}</td>
                      <td className={td}>
                        {l.username}
                        {l.kind !== 'LOGIN' ? (
                          <span className="ml-2">
                            <Status tone="neutral">{l.kind === 'REGISTER' ? 'Đăng ký' : 'Truy cập'}</Status>
                          </span>
                        ) : null}
                      </td>
                      <td className={`${td} whitespace-nowrap tabular-nums`}>{l.ip ?? '—'}</td>
                      <td className={td} title={l.userAgent ?? undefined}>
                        {l.device}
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
