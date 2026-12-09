import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { meApi, type Topup, type TopupInfo, type WalletSummary } from '../api/endpoints'
import { Button, Card, Checkbox, Empty, ErrorNote, Field, PageTitle, Pagination, Select, Status } from '../components/ui'
import { fieldError, td, tdNum, th } from '../components/table'
import { formatDate, formatVnd, parseWholeVnd } from '../lib/format'
import { tierLabel, topupStatus, txType } from '../lib/labels'
import { OTHER_BANK, SENDER_BANKS } from '../lib/banks'
import { BlobImage } from '../components/BlobImage'

export function WalletPage() {
  const balance = useQuery({ queryKey: ['me', 'balance'], queryFn: meApi.balance })
  const info = useQuery({ queryKey: ['topup-info'], queryFn: meApi.topupInfo })
  const summary = useQuery({ queryKey: ['me', 'wallet-summary'], queryFn: meApi.walletSummary })
  const [created, setCreated] = useState<Topup | null>(null)

  return (
    <>
      <PageTitle>Ví</PageTitle>
      <div className="mb-4 grid gap-4 sm:grid-cols-3">
        {/* Điểm nhấn: số dư như đầu một tờ biên lai — chữ số mono, đường kẻ chấm. */}
        <div className="rounded-xl bg-side p-6 text-white">
          <p className="text-sm text-side-muted">Số dư ví</p>
          <p className="money mt-3 text-[36px] font-medium leading-none" data-testid="balance">
            {balance.data ? formatVnd(balance.data.balance) : '…'}
          </p>
          <div className="mt-6 mb-3 border-t border-dashed border-side-active" />
          <p className="text-xs text-side-muted">Tiền nạp được cộng vào ví sau khi quản trị viên đối chiếu chuyển khoản</p>
        </div>
        <Stat label="Hạng thành viên" testId="wallet-tier">
          {summary.data ? tierLabel[summary.data.tier] : '…'}
        </Stat>
        <Stat label="Tổng tiền đã nạp" testId="wallet-total-topup" money>
          {summary.data ? formatVnd(summary.data.totalTopup) : '…'}
        </Stat>
      </div>
      <div className="grid gap-4 lg:grid-cols-[1fr_1.2fr]">
        <div className="flex flex-col gap-4">
          <ReceivingAccount info={info.data} error={info.error} />
          {summary.data ? <TopupForm info={info.data} saved={summary.data} onCreated={setCreated} /> : null}
          {created ? <TransferInstructions topup={created} qrVersion={info.data?.qrVersion ?? null} /> : null}
        </div>
        <TopupHistory />
      </div>
      <div className="mt-4">
        <Transactions />
      </div>
    </>
  )
}

function Stat({ label, testId, money, children }: { label: string; testId: string; money?: boolean; children: ReactNode }) {
  return (
    <div className="rounded-xl border border-stone-200 bg-white p-6">
      <p className="text-sm text-stone-500">{label}</p>
      <p className={`mt-3 text-2xl font-medium leading-none ${money ? 'money' : ''}`} data-testid={testId}>
        {children}
      </p>
    </div>
  )
}

/** Nút sao chép nhỏ cạnh một giá trị. */
function CopyButton({ value, label }: { value: string; label: string }) {
  const [copied, setCopied] = useState(false)
  useEffect(() => {
    if (!copied) return
    const t = setTimeout(() => setCopied(false), 1500)
    return () => clearTimeout(t)
  }, [copied])
  return (
    <button
      type="button"
      aria-label={`Sao chép ${label}`}
      onClick={() => navigator.clipboard?.writeText(value).then(() => setCopied(true), () => setCopied(false))}
      className="ml-2 rounded-md px-1.5 py-0.5 text-xs text-accent ring-1 ring-stone-200 transition-colors ring-inset hover:bg-stone-50"
    >
      {copied ? 'Đã chép' : 'Sao chép'}
    </button>
  )
}

/** Ảnh QR (cần đăng nhập nên tải bằng fetch rồi gán object URL). */
function QrImage({ version, testId = 'topup-qr', size = 'size-56' }: { version: string; testId?: string; size?: string }) {
  const q = useQuery({ queryKey: ['topup-qr', version], queryFn: () => meApi.topupQr(version), staleTime: Infinity, gcTime: 0 })
  if (!q.data) return null
  return <BlobImage blob={q.data} alt="Mã QR tài khoản nhận tiền" className={`mx-auto ${size} rounded-lg object-contain ring-1 ring-stone-200`} data-testid={testId} />
}

function ReceivingAccount({ info, error }: { info?: TopupInfo; error: unknown }) {
  return (
    <Card title="Tài khoản nhận tiền">
      <ErrorNote error={error} />
      {info && !info.accountNumber && !info.qrVersion ? <p className="text-sm text-stone-600">Website chưa cập nhật tài khoản nhận tiền, vui lòng liên hệ hỗ trợ</p> : null}
      {info && (info.accountNumber || info.qrVersion) ? (
        <div className="flex flex-col gap-4">
          <p className="text-center text-sm">
            Nạp tối thiểu: <strong className="money text-red-700">{formatVnd(info.min)}</strong> · Nạp tối đa:{' '}
            <strong className="money text-red-700">{formatVnd(info.max)}</strong>
          </p>
          {info.qrVersion ? <QrImage version={info.qrVersion} /> : null}
          {info.accountNumber ? (
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm" data-testid="receiving-account">
              <dt className="text-stone-500">Ngân hàng</dt>
              <dd>{info.bankName}</dd>
              <dt className="text-stone-500">Số tài khoản</dt>
              <dd>
                <span className="money text-base font-medium text-accent">{info.accountNumber}</span>
                <CopyButton value={info.accountNumber} label="số tài khoản" />
              </dd>
              <dt className="text-stone-500">Chủ tài khoản</dt>
              <dd className="font-medium">{info.accountName}</dd>
            </dl>
          ) : null}
          <p className="text-sm font-medium text-red-700">
            Tạo yêu cầu nạp bên dưới để nhận nội dung chuyển khoản. Nhập ĐÚNG nội dung khi chuyển (mã QR không có sẵn nội dung), sai nội dung sẽ chậm cộng tiền.
          </p>
          {info.notice ? (
            <p className="text-sm font-medium whitespace-pre-line text-red-700" data-testid="topup-notice">
              {info.notice}
            </p>
          ) : null}
        </div>
      ) : null}
    </Card>
  )
}

function TopupForm({ info, saved, onCreated }: { info?: TopupInfo; saved: WalletSummary; onCreated: (t: Topup) => void }) {
  const qc = useQueryClient()
  const savedBank = saved.senderBank ?? ''
  const savedIsListed = savedBank === '' || (SENDER_BANKS as readonly string[]).includes(savedBank)
  const [amount, setAmount] = useState('')
  const [senderName, setSenderName] = useState(saved.senderName ?? '')
  const [bankChoice, setBankChoice] = useState(savedIsListed ? savedBank : OTHER_BANK)
  const [otherBank, setOtherBank] = useState(savedIsListed ? '' : savedBank)
  const [remember, setRemember] = useState(true)
  const [localError, setLocalError] = useState<string>()

  const create = useMutation({
    mutationFn: (value: string) =>
      meApi.createTopup({ amount: value, senderName: senderName.trim(), senderBank: bankChoice === OTHER_BANK ? otherBank.trim() : bankChoice, remember }),
    onSuccess: (t) => {
      setAmount('')
      onCreated(t)
      qc.invalidateQueries({ queryKey: ['me'] })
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
  const fieldErr = ['amount', 'senderName', 'senderBank'].some((f) => fieldError(create.error, f))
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
        <Field
          label="Tên tài khoản chuyển tiền"
          placeholder="VD NGUYEN VAN A"
          value={senderName}
          onChange={(e) => setSenderName(e.target.value)}
          maxLength={100}
          hint="Ghi đúng tên chủ tài khoản bạn dùng để chuyển (in hoa, không dấu như trên sao kê)"
          error={fieldError(create.error, 'senderName')}
          required
        />
        <Select label="Ngân hàng chuyển (không bắt buộc)" value={bankChoice} onChange={setBankChoice}>
          <option value="">Không chọn</option>
          {SENDER_BANKS.map((b) => (
            <option key={b} value={b}>
              {b}
            </option>
          ))}
          <option value={OTHER_BANK}>{OTHER_BANK}</option>
        </Select>
        {bankChoice === OTHER_BANK ? (
          <Field label="Tên ngân hàng" value={otherBank} onChange={(e) => setOtherBank(e.target.value)} maxLength={100} error={fieldError(create.error, 'senderBank')} />
        ) : null}
        <Checkbox label="Lưu tên và ngân hàng chuyển cho lần sau" checked={remember} onChange={setRemember} />
        {create.error && !fieldErr ? <ErrorNote error={create.error} /> : null}
        <Button type="submit" disabled={create.isPending || !senderName.trim()}>
          {create.isPending ? 'Đang tạo…' : 'Tạo yêu cầu nạp'}
        </Button>
      </form>
    </Card>
  )
}

function TransferInstructions({ topup, qrVersion }: { topup: Topup; qrVersion: string | null }) {
  const wholeAmount = topup.amount.replace(/\.00$/, '')
  return (
    <Card title="Thông tin chuyển khoản">
      {qrVersion ? (
        <div className="mb-4">
          <QrImage version={qrVersion} testId="transfer-qr" size="size-48" />
          <p className="mt-2 text-center text-xs text-stone-500">Quét mã, nhập số tiền và nội dung bên dưới</p>
        </div>
      ) : null}
      <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
        <dt className="text-stone-500">Số tiền</dt>
        <dd>
          <span className="money font-medium">{formatVnd(topup.amount)}</span>
          <CopyButton value={wholeAmount} label="số tiền" />
        </dd>
        <dt className="text-stone-500">Nội dung</dt>
        <dd>
          <span className="money text-base font-medium text-accent" data-testid="topup-code">
            {topup.code}
          </span>
          <CopyButton value={topup.code} label="nội dung" />
        </dd>
        {topup.senderName ? (
          <>
            <dt className="text-stone-500">Người chuyển</dt>
            <dd>
              {topup.senderName}
              {topup.senderBank ? ` · ${topup.senderBank}` : ''}
            </dd>
          </>
        ) : null}
      </dl>
      <p className="mt-4 text-sm font-medium text-red-700">
        Lưu ý: nhập ĐÚNG nội dung <span className="money">{topup.code}</span> khi chuyển khoản, kể cả khi quét mã QR. Tiền được cộng sau khi quản trị viên đối chiếu.
      </p>
    </Card>
  )
}

function TopupHistory() {
  const [page, setPage] = useState(0)
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const rangeError = from && to && from > to ? 'Ngày bắt đầu phải trước ngày kết thúc' : undefined
  const qFrom = rangeError ? '' : from
  const qTo = rangeError ? '' : to
  const q = useQuery({ queryKey: ['me', 'topups', page, qFrom, qTo], queryFn: () => meApi.topups(page, qFrom, qTo) })
  const total = useQuery({ queryKey: ['me', 'topups', 'total', qFrom, qTo], queryFn: () => meApi.topupTotal(qFrom, qTo) })
  const setRange = (f: (v: string) => void) => (e: { target: { value: string } }) => {
    setPage(0)
    f(e.target.value)
  }
  return (
    <Card title="Yêu cầu nạp">
      <div className="mb-3 flex flex-wrap items-end gap-3">
        <Field label="Từ ngày" type="date" value={from} onChange={setRange(setFrom)} className="w-40" />
        <Field label="Đến ngày" type="date" value={to} onChange={setRange(setTo)} className="w-40" error={rangeError} />
        {from || to ? (
          <Button
            variant="secondary"
            size="sm"
            onClick={() => {
              setPage(0)
              setFrom('')
              setTo('')
            }}
          >
            Bỏ lọc
          </Button>
        ) : null}
      </div>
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
              <tbody className="divide-y divide-stone-100" data-testid="my-topups">
                {q.data.items.map((t) => (
                  <tr key={t.id}>
                    <td className={td}>
                      <span className="font-mono">{t.code}</span>
                      {t.senderName ? (
                        <p className="mt-0.5 text-xs text-stone-500">
                          {t.senderName}
                          {t.senderBank ? ` · ${t.senderBank}` : ''}
                        </p>
                      ) : null}
                    </td>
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
      {total.data ? (
        <p className="mt-3 flex justify-between border-t border-stone-200 pt-3 text-sm">
          <span className="text-stone-500">{from || to ? 'Tổng đã duyệt trong khoảng ngày' : 'Tổng đã duyệt'}</span>
          <span className="money font-medium" data-testid="topup-approved-total">
            {formatVnd(total.data.approvedTotal)}
          </span>
        </p>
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
