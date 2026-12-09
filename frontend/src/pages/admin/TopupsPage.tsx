import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi, type AdminTopup, type TopupStatus } from '../../api/endpoints'
import { Button, Card, ConfirmDialog, Empty, ErrorNote, Field, PageTitle, Pagination, Status } from '../../components/ui'
import { td, tdNum, th } from '../../components/table'
import { formatDate, formatVnd } from '../../lib/format'
import { topupStatus } from '../../lib/labels'

type Action = { kind: 'approve' | 'reject'; topup: AdminTopup }

export function TopupsPage() {
  const qc = useQueryClient()
  const [status, setStatus] = useState<TopupStatus | ''>('PENDING')
  const [qInput, setQInput] = useState('')
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  const [action, setAction] = useState<Action | null>(null)

  const filter = { status: status || undefined, q, page }
  const list = useQuery({
    queryKey: ['admin', 'topups', filter],
    queryFn: () => adminApi.topups(filter),
    refetchInterval: 30_000,
  })

  const run = useMutation({
    mutationFn: ({ a, reason }: { a: Action; reason: string }) =>
      a.kind === 'approve' ? adminApi.approveTopup(a.topup.id, reason) : adminApi.rejectTopup(a.topup.id, reason),
    onSuccess: () => {
      setAction(null)
      qc.invalidateQueries({ queryKey: ['admin'] })
    },
    onError: () => qc.invalidateQueries({ queryKey: ['admin', 'topups'] }),
  })

  const search = (e: FormEvent) => {
    e.preventDefault()
    setPage(0)
    setQ(qInput.trim())
  }

  const open = (a: Action) => {
    run.reset()
    setAction(a)
  }

  return (
    <>
      <PageTitle sub="Đối chiếu sao kê ngân hàng theo mã nạp, số tiền và tên người chuyển trước khi duyệt">Nạp tiền</PageTitle>
      <Card>
        <form onSubmit={search} className="mb-4 flex flex-wrap items-end gap-3">
          <Field label="Tìm mã nạp / tên đăng nhập / người chuyển" value={qInput} onChange={(e) => setQInput(e.target.value)} className="w-64" />
          <div className="flex flex-col gap-1.5">
            <label htmlFor="status-filter" className="text-sm font-medium text-stone-700">
              Trạng thái
            </label>
            <select
              id="status-filter"
              value={status}
              onChange={(e) => {
                setPage(0)
                setStatus(e.target.value as TopupStatus | '')
              }}
              className="h-10 rounded-lg border border-stone-200 bg-white px-3 text-sm transition-[border-color] hover:border-stone-300 focus:border-accent"
            >
              <option value="">Tất cả</option>
              <option value="PENDING">Chờ duyệt</option>
              <option value="APPROVED">Đã duyệt</option>
              <option value="REJECTED">Từ chối</option>
            </select>
          </div>
          <Button type="submit" variant="secondary">
            Lọc
          </Button>
        </form>

        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Không có yêu cầu nạp phù hợp</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Mã nạp</th>
                    <th className={th}>Người dùng</th>
                    <th className={th}>Người chuyển</th>
                    <th className={`${th} text-right`}>Số tiền</th>
                    <th className={th}>Trạng thái</th>
                    <th className={th}>Tạo lúc</th>
                    <th className={th}>
                      <span className="sr-only">Thao tác</span>
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {list.data.items.map((t) => (
                    <tr key={t.id} data-testid={`topup-row-${t.code}`}>
                      <td className={`${td} font-mono font-medium`}>{t.code}</td>
                      <td className={td}>{t.username}</td>
                      <td className={td} data-testid="topup-sender">
                        {t.senderName ?? <span className="text-stone-400">—</span>}
                        {t.senderBank ? <p className="mt-0.5 text-xs text-stone-500">{t.senderBank}</p> : null}
                      </td>
                      <td className={tdNum}>{formatVnd(t.amount)}</td>
                      <td className={td}>
                        <Status tone={topupStatus[t.status].tone}>{topupStatus[t.status].label}</Status>
                        {t.note ? <p className="mt-0.5 text-xs text-stone-500">{t.note}</p> : null}
                      </td>
                      <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(t.createdAt)}</td>
                      <td className={`${td} whitespace-nowrap text-right`}>
                        {t.status === 'PENDING' ? (
                          <div className="flex justify-end gap-1">
                            <Button size="sm" onClick={() => open({ kind: 'approve', topup: t })}>
                              Duyệt
                            </Button>
                            <Button size="sm" variant="danger" onClick={() => open({ kind: 'reject', topup: t })}>
                              Từ chối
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
        title={action?.kind === 'approve' ? `Duyệt nạp ${action.topup.code}` : `Từ chối nạp ${action?.topup.code ?? ''}`}
        description={
          action?.kind === 'approve' ? (
            <>
              Cộng <strong className="tabular-nums">{formatVnd(action.topup.amount)}</strong> cho <strong>{action.topup.username}</strong>.
              {action.topup.senderName ? (
                <>
                  {' '}
                  Người chuyển: <strong>{action.topup.senderName}</strong>
                  {action.topup.senderBank ? ` (${action.topup.senderBank})` : ''}.
                </>
              ) : null}{' '}
              Chỉ duyệt khi đã thấy tiền về đúng mã nạp.
            </>
          ) : action ? (
            <>
              Yêu cầu nạp <strong className="tabular-nums">{formatVnd(action.topup.amount)}</strong> của <strong>{action.topup.username}</strong> sẽ
              bị từ chối, không cộng tiền. Khách sẽ thấy lý do.
            </>
          ) : undefined
        }
        confirmLabel={action?.kind === 'approve' ? 'Duyệt và cộng tiền' : 'Từ chối'}
        danger={action?.kind === 'reject'}
        requireReason={action?.kind === 'reject'}
        reasonLabel={action?.kind === 'approve' ? 'Ghi chú' : 'Lý do'}
        pending={run.isPending}
        error={run.error}
        onConfirm={(reason) => action && run.mutate({ a: action, reason })}
      />
    </>
  )
}
