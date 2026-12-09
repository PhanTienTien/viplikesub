import { useState } from 'react'
import { Link } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { meApi, type CashflowFilter, type CashflowItem, type TxType } from '../api/endpoints'
import { Button, Card, Empty, ErrorNote, Field, PageTitle, Pagination, Select } from '../components/ui'
import { td, tdNum, th } from '../components/table'
import { formatDate, formatVnd } from '../lib/format'
import { txType } from '../lib/labels'

const TYPES: TxType[] = ['TOPUP', 'ORDER_DEBIT', 'REFUND', 'ADMIN_CREDIT', 'ADMIN_DEBIT']
const NO_FILTER: CashflowFilter = { from: '', to: '', type: '' }

/** Tổng có dấu; 0 thì không gắn dấu. */
function signed(v: string) {
  return /^-?0(\.0+)?$/.test(v) ? '0đ' : formatVnd(v, { sign: true })
}

function changeClass(amount: string) {
  return amount.startsWith('-') ? 'text-red-700' : 'text-emerald-700'
}

/** Chi tiết: dòng gắn đơn hiện mã đơn (mở trang Đơn hàng), dịch vụ, gói, số lượng; dòng khác hiện nội dung sổ cái. */
function Detail({ t }: { t: CashflowItem }) {
  if (t.orderId === null) return <span>{t.reason}</span>
  const label = t.type === 'REFUND' ? (t.reason.includes('một phần') ? 'Hoàn tiền một phần đơn' : 'Hoàn tiền đơn') : 'Đặt đơn'
  return (
    <span>
      {label}{' '}
      <Link to={`/don-hang?ma=${t.orderId}`} className="font-medium text-accent tabular-nums hover:underline" data-testid={`cashflow-order-${t.orderId}`}>
        #{t.orderId}
      </Link>
      {t.productName ? (
        <span className="block text-xs text-stone-500">
          {t.productName}
          {t.packageName && t.packageName !== t.productName ? ` · ${t.packageName}` : ''}
          {t.quantity !== null ? ` · SL ${t.quantity.toLocaleString('vi-VN')}` : ''}
        </span>
      ) : null}
    </span>
  )
}

export function CashflowPage() {
  const [page, setPage] = useState(0)
  const [filter, setFilter] = useState<CashflowFilter>(NO_FILTER)
  const rangeError = filter.from && filter.to && filter.from > filter.to ? 'Ngày bắt đầu phải trước ngày kết thúc' : undefined
  const applied: CashflowFilter = rangeError ? { ...filter, from: '', to: '' } : filter
  const list = useQuery({ queryKey: ['me', 'cashflow', page, applied], queryFn: () => meApi.cashflow(page, applied) })
  const total = useQuery({ queryKey: ['me', 'cashflow', 'total', applied], queryFn: () => meApi.cashflowTotal(applied) })
  const set = (k: keyof CashflowFilter) => (v: string) => {
    setPage(0)
    setFilter((f) => ({ ...f, [k]: v }))
  }
  const filtered = filter.from !== '' || filter.to !== '' || filter.type !== ''

  return (
    <>
      <PageTitle sub="Mọi khoản cộng và trừ trong ví: nạp tiền, đặt đơn, hoàn tiền và điều chỉnh của quản trị viên">Dòng tiền</PageTitle>
      <Card>
        <div className="mb-3 flex flex-wrap items-end gap-3">
          <Field label="Từ ngày" type="date" value={filter.from} onChange={(e) => set('from')(e.target.value)} className="w-40" />
          <Field label="Đến ngày" type="date" value={filter.to} onChange={(e) => set('to')(e.target.value)} className="w-40" error={rangeError} />
          <Select label="Thao tác" value={filter.type} onChange={set('type')} className="w-44">
            <option value="">Tất cả</option>
            {TYPES.map((t) => (
              <option key={t} value={t}>
                {txType[t]}
              </option>
            ))}
          </Select>
          {filtered ? (
            <Button
              variant="secondary"
              size="sm"
              onClick={() => {
                setPage(0)
                setFilter(NO_FILTER)
              }}
            >
              Bỏ lọc
            </Button>
          ) : null}
        </div>
        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>{filtered ? 'Không có biến động nào khớp bộ lọc' : 'Chưa có biến động nào'}</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            {/* Mobile: dạng danh sách để luôn thấy số tiền */}
            <ul className="-mx-4 divide-y divide-stone-100 sm:hidden">
              {list.data.items.map((t) => (
                <li key={t.id} className="flex items-start justify-between gap-3 px-4 py-3">
                  <div className="min-w-0 text-sm">
                    <p className="font-medium">{txType[t.type]}</p>
                    <Detail t={t} />
                    <p className="text-xs text-stone-500 tabular-nums">{formatDate(t.createdAt)}</p>
                  </div>
                  <div className="shrink-0 text-right tabular-nums">
                    <p className={`text-sm font-medium ${changeClass(t.amount)}`}>{formatVnd(t.amount, { sign: true })}</p>
                    <p className="text-xs text-stone-500">còn {formatVnd(t.balanceAfter)}</p>
                  </div>
                </li>
              ))}
            </ul>
            <div className="-mx-4 hidden overflow-x-auto sm:block">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Ngày tạo</th>
                    <th className={th}>Thao tác</th>
                    <th className={th}>Chi tiết</th>
                    <th className={`${th} text-right`}>Thay đổi</th>
                    <th className={`${th} text-right`}>Số dư</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100" data-testid="cashflow">
                  {list.data.items.map((t) => (
                    <tr key={t.id}>
                      <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(t.createdAt)}</td>
                      <td className={`${td} whitespace-nowrap`}>{txType[t.type]}</td>
                      <td className={td}>
                        <Detail t={t} />
                      </td>
                      <td className={`${tdNum} ${changeClass(t.amount)}`}>{formatVnd(t.amount, { sign: true })}</td>
                      <td className={tdNum}>{formatVnd(t.balanceAfter)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={setPage} />
          </>
        ) : null}
        {total.data ? (
          <dl className="mt-3 flex flex-wrap justify-end gap-x-6 gap-y-1 border-t border-stone-100 pt-3 text-sm tabular-nums">
            <div className="flex gap-2">
              <dt className="text-stone-500">Tổng cộng</dt>
              <dd className="font-medium text-emerald-700" data-testid="cashflow-credit">
                {signed(total.data.credit)}
              </dd>
            </div>
            <div className="flex gap-2">
              <dt className="text-stone-500">Tổng trừ</dt>
              <dd className="font-medium text-red-700" data-testid="cashflow-debit">
                {signed(total.data.debit)}
              </dd>
            </div>
          </dl>
        ) : null}
      </Card>
    </>
  )
}
