import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { partnerApi, type CatalogRunInfo } from '../../api/endpoints'
import { Button, Card, ErrorNote, PageTitle, Status } from '../../components/ui'
import { formatDate, formatVnd } from '../../lib/format'
import { ExchangeRateCard } from './ExchangeRateCard'
import { PartnerTopupCard } from './PartnerTopupCard'
import { runOutcome } from '../../lib/labels'

export function PartnerPage() {
  const qc = useQueryClient()
  const status = useQuery({ queryKey: ['admin', 'partner'], queryFn: partnerApi.status })
  const check = useMutation({
    mutationFn: partnerApi.check,
    onSuccess: (s) => qc.setQueryData(['admin', 'partner'], s),
  })
  const refresh = useMutation({
    mutationFn: partnerApi.refresh,
    onSettled: () => qc.invalidateQueries({ queryKey: ['admin'] }),
  })

  const s = status.data
  return (
    <>
      <PageTitle sub="Kết nối smm17.net qua SMM API v2. API key chỉ nằm trong biến môi trường máy chủ.">Đối tác</PageTitle>
      <ErrorNote error={status.error} />
      {s ? (
        <div className="grid gap-4 lg:grid-cols-2">
          <Card title="Kết nối" actions={<Button size="sm" variant="secondary" disabled={check.isPending || !s.enabled} onClick={() => check.mutate()}>{check.isPending ? 'Đang kiểm tra…' : 'Kiểm tra kết nối'}</Button>}>
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
              <dt className="text-stone-500">Trạng thái</dt>
              <dd data-testid="partner-enabled">
                {s.enabled && s.keyConfigured ? <Status tone="success">Đang bật</Status> : s.enabled ? <Status tone="warning">Bật nhưng thiếu key</Status> : <Status tone="neutral">Đang tắt</Status>}
              </dd>
              <dt className="text-stone-500">Số dư đối tác</dt>
              <dd className="font-medium tabular-nums" data-testid="partner-balance">
                {!s.balance ? '—' : s.currency === 'VND' ? formatVnd(s.balance) : `${s.balance.replace('.', ',')} ${s.currency ?? ''}`}
              </dd>
              <dt className="text-stone-500">Đo lúc</dt>
              <dd className="tabular-nums">{formatDate(s.balanceAt)}</dd>
              <dt className="text-stone-500">Lỗi gần nhất</dt>
              <dd className={s.lastError ? 'text-red-700' : 'text-stone-500'}>
                {s.lastError ? `${s.lastError} (${formatDate(s.lastErrorAt)})` : 'Không có'}
              </dd>
            </dl>
            <ErrorNote error={check.error} />
          </Card>

          <Card title="Danh mục dịch vụ" actions={<Button size="sm" variant="secondary" disabled={refresh.isPending || !s.enabled} onClick={() => refresh.mutate()}>{refresh.isPending ? 'Đang tải…' : 'Tải lại danh mục'}</Button>}>
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
              <dt className="text-stone-500">Dịch vụ đang có</dt>
              <dd className="tabular-nums">{s.servicesPresent}</dd>
              <dt className="text-stone-500">Lần tải gần nhất</dt>
              <dd>
                <RunLine run={s.lastRun} />
              </dd>
              <dt className="text-stone-500">Lần thành công</dt>
              <dd>
                <RunLine run={s.lastOkRun} />
              </dd>
            </dl>
            <p className="mt-3 text-sm text-stone-500">
              Tự tải mỗi 24 giờ. Tải lỗi hoặc rỗng thì không gỡ dịch vụ nào. rate của đối tác là giá theo tiền tệ đối tác cho {s.ratePer} đơn vị (đã đối chiếu bằng đơn thật ngày 07/12/2026).
            </p>
            <ErrorNote error={refresh.error} />
          </Card>

          <ExchangeRateCard />
          <PartnerTopupCard />
        </div>
      ) : null}
    </>
  )
}

function RunLine({ run }: { run: CatalogRunInfo | null }) {
  if (!run) return <span className="text-stone-500">Chưa có</span>
  const o = runOutcome[run.outcome]
  return (
    <span className="inline-flex flex-col gap-0.5">
      <Status tone={o.tone}>
        {o.label} · {run.serviceCount} dịch vụ{run.removedCount ? `, ${run.removedCount} bị gỡ` : ''}
        {run.stoppedCount ? `, ${run.stoppedCount} gói ngừng bán` : ''}
      </Status>
      <span className="text-xs text-stone-500 tabular-nums">{formatDate(run.finishedAt ?? run.startedAt)}</span>
      {run.error ? <span className="text-xs text-red-700">{run.error}</span> : null}
    </span>
  )
}
