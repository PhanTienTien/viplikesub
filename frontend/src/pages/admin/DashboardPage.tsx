import { useState } from 'react'
import { Link } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { AlertTriangle, Banknote, ShoppingCart, Wallet, type LucideIcon } from 'lucide-react'
import { opsApi, type DashboardDay } from '../../api/endpoints'
import { BarChart } from '../../components/BarChart'
import { Card, ErrorNote, PageTitle, Select } from '../../components/ui'
import { formatDate, formatVnd } from '../../lib/format'

const TONES = {
  emerald: 'bg-emerald-50 text-emerald-700 ring-emerald-200',
  sky: 'bg-sky-50 text-sky-700 ring-sky-200',
  amber: 'bg-amber-50 text-amber-700 ring-amber-200',
  violet: 'bg-violet-50 text-violet-700 ring-violet-200',
}

/** Thẻ số: ô icon nhỏ mang màu riêng, nhãn, con số, một dòng so sánh. */
function Stat({
  label,
  value,
  sub,
  to,
  warn,
  money,
  testId,
  icon: Icon,
  tone,
}: {
  label: string
  value: string
  sub?: string
  to?: string
  warn?: boolean
  money?: boolean
  testId?: string
  icon: LucideIcon
  tone: keyof typeof TONES
}) {
  const body = (
    <div className="h-full rounded-xl border border-stone-200 bg-white px-5 py-4" data-testid={testId}>
      <p className="flex items-center gap-2.5 text-sm text-stone-500">
        <span aria-hidden className={`flex size-7 items-center justify-center rounded-lg ring-1 ring-inset ${TONES[tone]}`}>
          <Icon size={16} strokeWidth={1.5} />
        </span>
        {label}
      </p>
      <p className={`mt-3 text-[28px] font-medium leading-none tabular-nums ${money ? 'money' : ''} ${warn ? 'text-amber-700' : 'text-stone-900'}`}>{value}</p>
      {sub ? <p className="mt-2 text-xs text-stone-500">{sub}</p> : null}
    </div>
  )
  return to ? (
    <Link to={to} className="block h-full rounded-xl transition-colors hover:[&>div]:border-stone-300">
      {body}
    </Link>
  ) : (
    body
  )
}

function Row({ label, value, sub, to, warn }: { label: string; value: string; sub?: string; to: string; warn?: boolean }) {
  return (
    <Link to={to} className="flex items-baseline justify-between gap-4 rounded-lg px-2 py-3 transition-colors hover:bg-stone-100">
      <span className="text-sm text-stone-600">
        {label}
        {sub ? <span className="block text-xs text-stone-500">{sub}</span> : null}
      </span>
      <span className={`money text-sm font-medium ${warn ? 'text-amber-700' : 'text-stone-900'}`}>{value}</span>
    </Link>
  )
}

/** Số đơn theo ngày: danh sách có thanh mảnh (khác loại với biểu đồ chính). */
function OrdersList({ days }: { days: DashboardDay[] }) {
  const recent = days.slice(-7).reverse()
  const max = Math.max(1, ...recent.map((d) => d.orders))
  return (
    <ul className="flex flex-col gap-2" data-testid="orders-by-day">
      {recent.map((d) => (
        <li key={d.date} className="grid grid-cols-[3.5rem_1fr_3rem] items-center gap-3 text-sm">
          <span className="text-stone-500 tabular-nums">{label(d.date)}</span>
          <span className="h-1.5 rounded-full bg-stone-100">
            <span className="block h-1.5 rounded-full bg-stone-400" style={{ width: `${(d.orders / max) * 100}%` }} />
          </span>
          <span className="text-right tabular-nums text-stone-800">{d.orders.toLocaleString('vi-VN')}</span>
        </li>
      ))}
    </ul>
  )
}

function label(iso: string) {
  const [, m, dd] = iso.split('-')
  return `${dd}/${m}`
}

export function DashboardPage() {
  const [days, setDays] = useState(14)
  const q = useQuery({ queryKey: ['admin', 'dashboard', days], queryFn: () => opsApi.dashboard(days), refetchInterval: 60_000 })
  const d = q.data
  const topups = d ? d.days.reduce((s, x) => s + Number(x.topups), 0).toFixed(2) : '0'

  return (
    <>
      <PageTitle sub="Ngày tính theo giờ Việt Nam. Doanh thu là tiền khách trả cho đơn, đã trừ tiền hoàn">Tổng quan</PageTitle>
      <ErrorNote error={q.error} />
      {d ? (
        <div className="flex flex-col gap-4">
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            <Stat label="Doanh thu hôm nay" value={formatVnd(d.revenueToday)} sub={`7 ngày gần nhất ${formatVnd(d.revenue7d)}`} money testId="tile-revenue" icon={Banknote} tone="emerald" />
            <Stat label="Đơn hôm nay" value={d.ordersToday.toLocaleString('vi-VN')} testId="tile-orders" icon={ShoppingCart} tone="sky" />
            <Stat label="Đơn cần kiểm tra" value={String(d.needsReview)} to="/admin/don-hang?status=NEEDS_REVIEW" warn={d.needsReview > 0} icon={AlertTriangle} tone="amber" />
            <Stat label="Nạp tiền chờ duyệt" value={String(d.pendingTopups)} to="/admin/nap-tien" warn={d.pendingTopups > 0} icon={Wallet} tone="violet" />
          </div>

          <div className="grid gap-4 lg:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
            <Card
              title="Doanh thu theo ngày"
              actions={
                <div className="w-36">
                  <Select label="Khoảng thời gian" value={String(days)} onChange={(v) => setDays(Number(v))}>
                    <option value="7">7 ngày</option>
                    <option value="14">14 ngày</option>
                    <option value="30">30 ngày</option>
                  </Select>
                </div>
              }
            >
              <BarChart
                title="Doanh thu mỗi ngày (đ)"
                height={300}
                highlight={d.days.length - 1}
                data={d.days.map((x) => ({ key: x.date, label: label(x.date), value: Math.max(0, Number(x.revenue)), display: formatVnd(x.revenue) }))}
              />
              <p className="mt-3 text-xs text-stone-500">
                Hôm nay mang màu nhấn · nạp tiền đã duyệt trong kỳ <span className="money">{formatVnd(topups)}</span>
              </p>
            </Card>

            <div className="flex flex-col gap-4">
              <Card title="Vận hành">
                <div className="-mx-2 -my-1 divide-y divide-stone-200/70">
                  <Row
                    label="Số dư đối tác"
                    sub={d.partnerBalanceAt ? `Đo lúc ${formatDate(d.partnerBalanceAt)}` : 'Chưa đo'}
                    value={d.partnerBalance ? formatVnd(d.partnerBalance) : '—'}
                    to="/admin/doi-tac"
                  />
                  <Row label="Gói đang bán" value={String(d.activePackages)} to="/admin/san-pham" />
                  <Row label="Gói ngừng bán" value={String(d.stoppedPackages)} to="/admin/san-pham" warn={d.stoppedPackages > 0} />
                  <Row label="Cảnh báo chưa gửi" value={String(d.pendingAlerts)} to="/admin/canh-bao" warn={d.pendingAlerts > 0} />
                </div>
              </Card>
              <Card title="Số đơn 7 ngày gần nhất">
                <OrdersList days={d.days} />
              </Card>
            </div>
          </div>
        </div>
      ) : null}
    </>
  )
}
