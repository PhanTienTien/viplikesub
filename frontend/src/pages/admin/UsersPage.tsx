import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi, adminResellerApi, type AdminUser, type Tier } from '../../api/endpoints'
import { Button, Card, ConfirmDialog, Empty, ErrorNote, Field, PageTitle, Pagination, Select, Status } from '../../components/ui'
import { td, tdNum, th } from '../../components/table'
import { formatDate, formatVnd, parseVndAmount } from '../../lib/format'
import { TIERS, tierLabel } from '../../lib/labels'

type Action =
  | { kind: 'lock'; user: AdminUser }
  | { kind: 'unlock'; user: AdminUser }
  | { kind: 'adjust'; user: AdminUser; direction: 'CREDIT' | 'DEBIT' }
  | { kind: 'tier'; user: AdminUser }
  | { kind: 'api-allow'; user: AdminUser }
  | { kind: 'api-deny'; user: AdminUser }
  | { kind: 'api-revoke'; user: AdminUser }

export function UsersPage() {
  const qc = useQueryClient()
  const navigate = useNavigate()
  const [qInput, setQInput] = useState('')
  const [q, setQ] = useState('')
  const [locked, setLocked] = useState<'' | 'true' | 'false'>('')
  const [page, setPage] = useState(0)
  const [action, setAction] = useState<Action | null>(null)
  const [amount, setAmount] = useState('')
  const [amountError, setAmountError] = useState<string>()
  const [tier, setTier] = useState<Tier>('REGULAR')

  const filter = { q, locked: locked === '' ? undefined : locked === 'true', page }
  const list = useQuery({ queryKey: ['admin', 'users', filter], queryFn: () => adminApi.users(filter) })

  const run = useMutation({
    mutationFn: async ({ a, reason }: { a: Action; reason: string }) => {
      if (a.kind === 'lock') return adminApi.lock(a.user.id, reason)
      if (a.kind === 'unlock') return adminApi.unlock(a.user.id, reason)
      if (a.kind === 'tier') return adminApi.setTier(a.user.id, tier, reason)
      if (a.kind === 'api-revoke') return adminResellerApi.revokeKey(a.user.id, reason)
      if (a.kind !== 'adjust') return adminResellerApi.access(a.user.id, a.kind === 'api-allow', reason)
      const value = parseVndAmount(amount)
      if (!value) throw new Error('amount')
      return adminApi.adjust(a.user.id, a.direction, value, reason)
    },
    onSuccess: () => {
      setAction(null)
      qc.invalidateQueries({ queryKey: ['admin', 'users'] })
    },
  })

  const open = (a: Action) => {
    run.reset()
    setAmount('')
    setAmountError(undefined)
    setTier(a.user.tier)
    setAction(a)
  }

  const search = (e: FormEvent) => {
    e.preventDefault()
    setPage(0)
    setQ(qInput.trim())
  }

  const confirm = (reason: string) => {
    if (!action) return
    if (action.kind === 'adjust' && !parseVndAmount(amount)) {
      setAmountError('Số tiền không hợp lệ (tối đa 2 số lẻ, ví dụ 50000 hoặc 1.500,50)')
      return
    }
    setAmountError(undefined)
    run.mutate({ a: action, reason })
  }

  return (
    <>
      <PageTitle>Người dùng</PageTitle>
      <Card>
        <form onSubmit={search} className="mb-4 flex flex-wrap items-end gap-3">
          <Field label="Tìm tên đăng nhập / email" value={qInput} onChange={(e) => setQInput(e.target.value)} className="w-64" />
          <div className="flex flex-col gap-1.5">
            <label htmlFor="locked-filter" className="text-sm font-medium text-stone-700">
              Trạng thái
            </label>
            <select
              id="locked-filter"
              value={locked}
              onChange={(e) => {
                setPage(0)
                setLocked(e.target.value as typeof locked)
              }}
              className="h-10 rounded-lg border border-stone-200 bg-white px-3 text-sm transition-[border-color] hover:border-stone-300 focus:border-accent"
            >
              <option value="">Tất cả</option>
              <option value="false">Đang hoạt động</option>
              <option value="true">Đã khoá</option>
            </select>
          </div>
          <Button type="submit" variant="secondary">
            Lọc
          </Button>
        </form>

        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Không có người dùng phù hợp</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Tên đăng nhập</th>
                    <th className={th}>Email</th>
                    <th className={th}>Cấp</th>
                    <th className={th}>Trạng thái</th>
                    <th className={th}>API</th>
                    <th className={`${th} text-right`}>Số dư</th>
                    <th className={th}>Ngày tạo</th>
                    <th className={th}>
                      <span className="sr-only">Thao tác</span>
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {list.data.items.map((u) => (
                    <tr key={u.id} data-testid={`user-row-${u.username}`}>
                      <td className={`${td} font-medium`}>
                        {u.username}
                        {u.role === 'ADMIN' ? <span className="ml-2 text-xs text-stone-500">admin</span> : null}
                      </td>
                      <td className={`${td} text-stone-600`}>{u.email}</td>
                      <td className={td}>{tierLabel[u.tier]}</td>
                      <td className={td}>
                        {u.locked ? <Status tone="danger">Đã khoá</Status> : <Status tone="success">Hoạt động</Status>}
                      </td>
                      <td className={`${td} whitespace-nowrap text-stone-600`}>{u.apiAllowed ? (u.apiKeyHint ? `Key …${u.apiKeyHint}` : 'Đã cấp quyền') : '—'}</td>
                      <td className={tdNum}>{formatVnd(u.balance)}</td>
                      <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(u.createdAt)}</td>
                      <td className={`${td} whitespace-nowrap text-right`}>
                        <div className="flex justify-end gap-1">
                          <Button size="sm" variant="ghost" onClick={() => navigate(`/admin/lich-su-dang-nhap?q=${encodeURIComponent(u.username)}`)}>
                            Đăng nhập
                          </Button>
                          {u.role !== 'ADMIN' ? (
                            <Button size="sm" variant="ghost" onClick={() => open({ kind: 'tier', user: u })}>
                              Cấp
                            </Button>
                          ) : null}
                          {u.role !== 'ADMIN' ? (
                            <Button size="sm" variant="ghost" onClick={() => open({ kind: u.apiAllowed ? 'api-deny' : 'api-allow', user: u })}>
                              {u.apiAllowed ? 'Bỏ quyền API' : 'Cấp API'}
                            </Button>
                          ) : null}
                          {u.apiKeyHint ? (
                            <Button size="sm" variant="ghost" onClick={() => open({ kind: 'api-revoke', user: u })}>
                              Thu hồi key
                            </Button>
                          ) : null}
                          <Button size="sm" variant="ghost" onClick={() => open({ kind: 'adjust', user: u, direction: 'CREDIT' })}>
                            Cộng
                          </Button>
                          <Button size="sm" variant="ghost" onClick={() => open({ kind: 'adjust', user: u, direction: 'DEBIT' })}>
                            Trừ
                          </Button>
                          {u.role !== 'ADMIN' ? (
                            u.locked ? (
                              <Button size="sm" variant="ghost" onClick={() => open({ kind: 'unlock', user: u })}>
                                Mở khoá
                              </Button>
                            ) : (
                              <Button size="sm" variant="ghost" className="text-red-700" onClick={() => open({ kind: 'lock', user: u })}>
                                Khoá
                              </Button>
                            )
                          ) : null}
                        </div>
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
        title={dialogTitle(action)}
        description={action ? dialogDescription(action) : undefined}
        confirmLabel={action?.kind === 'lock' ? 'Khoá tài khoản' : 'Xác nhận'}
        danger={action?.kind === 'lock' || action?.kind === 'api-deny' || action?.kind === 'api-revoke' || (action?.kind === 'adjust' && action.direction === 'DEBIT')}
        requireReason
        pending={run.isPending}
        error={run.error instanceof Error && run.error.message === 'amount' ? null : run.error}
        onConfirm={confirm}
      >
        {action?.kind === 'adjust' ? (
          <Field label="Số tiền (đ)" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} error={amountError} autoFocus />
        ) : null}
        {action?.kind === 'tier' ? (
          <Select label="Cấp khách" value={tier} onChange={(v) => setTier(v as Tier)}>
            {TIERS.map((t) => (
              <option key={t} value={t}>
                {tierLabel[t]}
              </option>
            ))}
          </Select>
        ) : null}
      </ConfirmDialog>
    </>
  )
}

function dialogTitle(a: Action | null) {
  if (!a) return ''
  if (a.kind === 'lock') return `Khoá tài khoản ${a.user.username}`
  if (a.kind === 'unlock') return `Mở khoá tài khoản ${a.user.username}`
  if (a.kind === 'api-allow') return `Cấp quyền API cho ${a.user.username}`
  if (a.kind === 'api-deny') return `Bỏ quyền API của ${a.user.username}`
  if (a.kind === 'api-revoke') return `Thu hồi API key của ${a.user.username}`
  if (a.kind === 'tier') return `Đổi cấp khách ${a.user.username}`
  return `${a.direction === 'CREDIT' ? 'Cộng tiền cho' : 'Trừ tiền của'} ${a.user.username}`
}

function dialogDescription(a: Action) {
  if (a.kind === 'lock') return 'Người dùng bị đăng xuất ngay và không đăng nhập được cho tới khi mở khoá.'
  if (a.kind === 'unlock') return 'Người dùng sẽ đăng nhập lại được.'
  if (a.kind === 'api-allow') return 'Khách tự tạo được API key và đặt đơn bằng số dư ví của mình.'
  if (a.kind === 'api-deny') return 'API key hiện tại bị xoá ngay. Cấp lại quyền thì khách phải tạo key mới.'
  if (a.kind === 'api-revoke') return 'Key ngừng hoạt động ngay. Khách vẫn còn quyền và tạo được key mới.'
  if (a.kind === 'tier') return `Cấp hiện tại: ${tierLabel[a.user.tier]}. Giá theo cấp áp dụng cho đơn đặt sau khi đổi.`
  return `Số dư hiện tại: ${formatVnd(a.user.balance)}. Thao tác được ghi vào lịch sử.`
}
