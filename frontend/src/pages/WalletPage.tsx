import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { meApi, type Topup, type TopupInfo } from '../api/endpoints'
import { Button, Card, Empty, ErrorNote, Field, PageTitle, Pagination, Status } from '../components/ui'
import { fieldError, td, tdNum, th } from '../components/table'
import { formatDate, formatVnd, parseWholeVnd } from '../lib/format'
import { topupStatus, txType } from '../lib/labels'

export function WalletPage() {
  const balance = useQuery({ queryKey: ['me', 'balance'], queryFn: meApi.balance })
  const info = useQuery({ queryKey: ['topup-info'], queryFn: meApi.topupInfo })
  const [created, setCreated] = useState<Topup | null>(null)

  return (
    <>
      <PageTitle>Ví</PageTitle>
      <div className="grid gap-4 lg:grid-cols-[1fr_1.2fr]">
        <div className="flex flex-col gap-4">
          {/* Điểm nhấn: số dư như đầu một tờ biên lai — chữ số mono, đường kẻ chấm, hạn mức nạp. */}
          <div className="rounded-xl bg-side p-6 text-white">
            <p className="text-sm text-side-muted">Số dư ví</p>
            <p className="money mt-3 text-[36px] font-medium leading-none" data-testid="balance">
              {balance.data ? formatVnd(balance.data.balance) : '…'}
            </p>
            <div className="mt-6 mb-3 border-t border-dashed border-side-active" />
            <p className="text-xs text-side-muted">Tiền nạp được cộng vào ví sau khi quản trị viên đối chiếu chuyển khoản</p>
          </div>
          <TopupForm info={info.data} onCreated={setCreated} />
          {created && info.data ? <TransferInstructions topup={created} info={info.data} /> : null}
        </div>
        <TopupHistory />
      </div>
      <div className="mt-4">
        <Transactions />
      </div>
    </>
  )
}

function TopupForm({ info, onCreated }: { info?: TopupInfo; onCreated: (t: Topup) => void }) {
  const qc = useQueryClient()
  const [amount, setAmount] = useState('')
  const [localError, setLocalError] = useState<string>()

  const create = useMutation({
    mutationFn: (value: string) => meApi.createTopup(value),
    onSuccess: (t) => {
      setAmount('')
      onCreated(t)
      qc.invalidateQueries({ queryKey: ['me', 'topups'] })
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    const value = parseWholeVnd(amount)
    if (!value) {
      setLocalError('Nhập số tiền là số nguyên, ví dụ 100000')
      return
    }
    setLocalError(undefined)
    create.mutate(value)
  }

  const limits = info ? `Từ ${formatVnd(info.min)} đến ${formatVnd(info.max)} mỗi lần` : undefined
  return (
    <Card title="Nạp tiền">
      <form onSubmit={submit} className="flex flex-col gap-3">
        <Field
          label="Số tiền (đ)"
          inputMode="numeric"
          placeholder="100000"
          value={amount}
          onChange={(e) => setAmount(e.target.value)}
          hint={limits}
          error={localError ?? fieldError(create.error, 'amount')}
        />
        {create.error && !fieldError(create.error, 'amount') ? <ErrorNote error={create.error} /> : null}
        <Button type="submit" disabled={create.isPending}>
          {create.isPending ? 'Đang tạo…' : 'Tạo yêu cầu nạp'}
        </Button>
      </form>
    </Card>
  )
}

function TransferInstructions({ topup, info }: { topup: Topup; info: TopupInfo }) {
  const missingBank = !info.accountNumber
  return (
    <Card title="Thông tin chuyển khoản">
      {missingBank ? (
        <p className="text-sm text-stone-600">Website chưa cập nhật tài khoản nhận tiền, vui lòng liên hệ hỗ trợ</p>
      ) : (
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
          <dt className="text-stone-500">Ngân hàng</dt>
          <dd>{info.bankName}</dd>
          <dt className="text-stone-500">Số tài khoản</dt>
          <dd className="font-medium tabular-nums">{info.accountNumber}</dd>
          <dt className="text-stone-500">Chủ tài khoản</dt>
          <dd>{info.accountName}</dd>
          <dt className="text-stone-500">Số tiền</dt>
          <dd className="money font-medium">{formatVnd(topup.amount)}</dd>
          <dt className="text-stone-500">Nội dung</dt>
          <dd className="money text-base font-medium text-accent" data-testid="topup-code">
            {topup.code}
          </dd>
        </dl>
      )}
      <p className="mt-4 text-sm text-stone-500">Ghi đúng nội dung chuyển khoản. Tiền được cộng sau khi quản trị viên đối chiếu.</p>
    </Card>
  )
}

function TopupHistory() {
  const [page, setPage] = useState(0)
  const q = useQuery({ queryKey: ['me', 'topups', page], queryFn: () => meApi.topups(page) })
  return (
    <Card title="Yêu cầu nạp">
      <ErrorNote error={q.error} />
      {q.data && q.data.items.length === 0 ? <Empty>Chưa có yêu cầu nạp nào</Empty> : null}
      {q.data && q.data.items.length > 0 ? (
        <>
          <div className="-mx-4 overflow-x-auto">
            <table className="w-full">
              <thead className="border-b border-stone-200">
                <tr>
                  <th className={th}>Mã</th>
                  <th className={`${th} text-right`}>Số tiền</th>
                  <th className={th}>Trạng thái</th>
                  <th className={th}>Thời gian</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {q.data.items.map((t) => (
                  <tr key={t.id}>
                    <td className={`${td} font-mono`}>{t.code}</td>
                    <td className={tdNum}>{formatVnd(t.amount)}</td>
                    <td className={td}>
                      <Status tone={topupStatus[t.status].tone}>{topupStatus[t.status].label}</Status>
                      {t.status === 'REJECTED' && t.note ? <p className="mt-0.5 text-xs text-stone-500">{t.note}</p> : null}
                    </td>
                    <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(t.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination page={q.data.page} size={q.data.size} total={q.data.total} onPage={setPage} />
        </>
      ) : null}
    </Card>
  )
}

function Transactions() {
  const [page, setPage] = useState(0)
  const q = useQuery({ queryKey: ['me', 'transactions', page], queryFn: () => meApi.transactions(page) })
  return (
    <Card title="Lịch sử biến động">
      <ErrorNote error={q.error} />
      {q.data && q.data.items.length === 0 ? <Empty>Chưa có biến động nào</Empty> : null}
      {q.data && q.data.items.length > 0 ? (
        <>
          {/* Mobile: dạng danh sách để luôn thấy số tiền */}
          <ul className="-mx-4 divide-y divide-stone-100 sm:hidden">
            {q.data.items.map((t) => (
              <li key={t.id} className="flex items-start justify-between gap-3 px-4 py-3">
                <div className="min-w-0">
                  <p className="text-sm">{t.reason}</p>
                  <p className="text-xs text-stone-500 tabular-nums">
                    {txType[t.type]} · {formatDate(t.createdAt)}
                  </p>
                </div>
                <div className="shrink-0 text-right tabular-nums">
                  <p className={`text-sm font-medium ${t.amount.startsWith('-') ? 'text-red-700' : 'text-emerald-700'}`}>{formatVnd(t.amount, { sign: true })}</p>
                  <p className="text-xs text-stone-500">còn {formatVnd(t.balanceAfter)}</p>
                </div>
              </li>
            ))}
          </ul>
          <div className="-mx-4 hidden overflow-x-auto sm:block">
            <table className="w-full">
              <thead className="border-b border-stone-200">
                <tr>
                  <th className={th}>Thời gian</th>
                  <th className={th}>Loại</th>
                  <th className={th}>Nội dung</th>
                  <th className={`${th} text-right`}>Số tiền</th>
                  <th className={`${th} text-right`}>Số dư sau</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100" data-testid="transactions">
                {q.data.items.map((t) => (
                  <tr key={t.id}>
                    <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(t.createdAt)}</td>
                    <td className={`${td} whitespace-nowrap`}>{txType[t.type]}</td>
                    <td className={td}>{t.reason}</td>
                    <td className={`${tdNum} ${t.amount.startsWith('-') ? 'text-red-700' : 'text-emerald-700'}`}>
                      {formatVnd(t.amount, { sign: true })}
                    </td>
                    <td className={tdNum}>{formatVnd(t.balanceAfter)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination page={q.data.page} size={q.data.size} total={q.data.total} onPage={setPage} />
        </>
      ) : null}
    </Card>
  )
}
