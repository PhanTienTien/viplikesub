import { useState } from 'react'
import { Link } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { opsApi } from '../../api/endpoints'
import { BarChart } from '../../components/BarChart'
import { Card, ErrorNote, PageTitle, Select } from '../../components/ui'
import { formatDate, formatVnd } from '../../lib/format'

function Tile({ label, value, sub, to, warn, testId }: { label: string; value: string; sub?: string; to?: string; warn?: boolean; testId?: string }) {
  const body = (
    <div className="rounded-lg border border-stone-200 bg-white p-4" data-testid={testId}>
      <p className="text-sm text-stone-500">{label}</p>
      <p className={`mt-1 text-2xl font-semibold tabular-nums ${warn ? 'text-amber-700' : 'text-stone-900'}`}>{value}</p>
      {sub ? <p className="mt-0.5 text-xs text-stone-500">{sub}</p> : null}
    </div>
  )
  return to ? (
    <Link to={to} className="block rounded-lg hover:ring-1 hover:ring-stone-300">
      {body}
    </Link>
  ) : (
    body
  )
}

export function DashboardPage() {
  const [days, setDays] = useState(14)
  const q = useQuery({ queryKey: ['admin', 'dashboard', days], queryFn: () => opsApi.dashboard(days), refetchInterval: 60_000 })
  const d = q.data

  const label = (iso: string) => {
    const [, m, dd] = iso.split('-')
    return `${dd}/${m}`
  }

  return (
    <>
      <PageTitle sub="Ngày tính theo giờ Việt Nam. Doanh thu = tiền khách trả cho đơn trừ tiền đã hoàn.">Tổng quan</PageTitle>
      <ErrorNote error={q.error} />
      {d ? (
        <>
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
            <Tile label="Doanh thu hôm nay" value={formatVnd(d.revenueToday)} sub={`7 ngày: ${formatVnd(d.revenue7d)}`} testId="tile-revenue" />
            <Tile label="Đơn hôm nay" value={d.ordersToday.toLocaleString('vi-VN')} testId="tile-orders" />
            <Tile label="Đơn cần kiểm tra" value={String(d.needsReview)} to="/admin/don-hang?status=NEEDS_REVIEW" warn={d.needsReview > 0} />
            <Tile label="Nạp tiền chờ duyệt" value={String(d.pendingTopups)} to="/admin/nap-tien" warn={d.pendingTopups > 0} />
            <Tile
              label="Số dư đối tác"
              value={d.partnerBalance ? formatVnd(d.partnerBalance) : '—'}
              sub={d.partnerBalanceAt ? `Đo lúc ${formatDate(d.partnerBalanceAt)}` : 'Chưa đo'}
              to="/admin/doi-tac"
            />
            <Tile label="Gói đang bán" value={String(d.activePackages)} to="/admin/san-pham" />
            <Tile label="Gói ngừng bán" value={String(d.stoppedPackages)} to="/admin/san-pham" warn={d.stoppedPackages > 0} />
            <Tile label="Cảnh báo chưa gửi" value={String(d.pendingAlerts)} to="/admin/canh-bao" warn={d.pendingAlerts > 0} />
          </div>

          <Card className="mt-4" title="Theo ngày" actions={
            <div className="w-36">
              <Select label="Khoảng thời gian" value={String(days)} onChange={(v) => setDays(Number(v))}>
                <option value="7">7 ngày</option>
                <option value="14">14 ngày</option>
                <option value="30">30 ngày</option>
              </Select>
            </div>
          }>
            <div className="grid gap-6 lg:grid-cols-2">
              <BarChart
                integer
                title="Số đơn mỗi ngày"
                data={d.days.map((x) => ({ key: x.date, label: label(x.date), value: x.orders, display: `${x.orders.toLocaleString('vi-VN')} đơn` }))}
              />
              <BarChart
                title="Doanh thu mỗi ngày (đ)"
                data={d.days.map((x) => ({ key: x.date, label: label(x.date), value: Math.max(0, Number(x.revenue)), display: formatVnd(x.revenue) }))}
              />
            </div>
            <p className="mt-3 text-xs text-stone-500">
              Nạp tiền đã duyệt trong kỳ: {formatVnd(d.days.reduce((s, x) => s + Number(x.topups), 0).toFixed(2))} · Giá vốn đối tác báo về (tham khảo, đơn vị chưa xác nhận):{' '}
              {d.days.reduce((s, x) => s + Number(x.partnerCharge), 0).toLocaleString('vi-VN', { maximumFractionDigits: 2 })}
            </p>
          </Card>
        </>
      ) : null}
    </>
  )
}
