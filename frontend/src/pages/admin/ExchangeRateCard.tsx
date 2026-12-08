import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { partnerApi, type ExchangeRate } from '../../api/endpoints'
import { Button, Card, Checkbox, ErrorNote, Field } from '../../components/ui'
import { formatDate, formatVnd } from '../../lib/format'

/**
 * Tỷ giá USD. Giá vốn theo lần nạp smm17 gần nhất (thẻ "Lần nạp smm17"); chưa ghi lần nạp thì theo Vietcombank + 1%.
 * Vietcombank tự cập nhật mỗi 6 giờ, nhập tay khi nguồn lỗi hoặc tỷ giá biến động lớn.
 */
export function ExchangeRateCard() {
  const qc = useQueryClient()
  const [rate, setRate] = useState('')
  const [reason, setReason] = useState('')
  const [confirmed, setConfirmed] = useState(false)
  const q = useQuery({ queryKey: ['admin', 'exchange-rate'], queryFn: partnerApi.exchangeRate })
  const done = (v: ExchangeRate) => {
    qc.setQueryData(['admin', 'exchange-rate'], v)
    return qc.invalidateQueries({ queryKey: ['admin'] })
  }
  const refresh = useMutation({ mutationFn: partnerApi.refreshRate, onSuccess: done })
  const save = useMutation({
    mutationFn: () => partnerApi.setRate(rate.trim().replace(/\./g, '').replace(',', '.'), reason),
    onSuccess: (v) => {
      setRate('')
      setReason('')
      setConfirmed(false)
      return done(v)
    },
  })
  const r = q.data
  const submit = (e: FormEvent) => {
    e.preventDefault()
    save.mutate()
  }
  return (
    <Card title="Tỷ giá USD" actions={<Button size="sm" variant="secondary" disabled={refresh.isPending} onClick={() => refresh.mutate()}>{refresh.isPending ? 'Đang lấy…' : 'Cập nhật ngay'}</Button>}>
      <ErrorNote error={q.error ?? refresh.error} />
      {r ? (
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
          <dt className="text-stone-500">Dùng tính giá vốn</dt>
          <dd className="font-medium tabular-nums" data-testid="fx-cost-rate">
            {r.costRate ? formatVnd(r.costRate) : 'Chưa có'}
            <span className="ml-2 font-normal text-stone-500" data-testid="fx-cost-source">
              {r.costSource === 'TOPUP' ? `theo lần nạp smm17 ${formatDate(r.topupAt)}` : r.costSource === 'BANK' ? 'Vietcombank + 1% dự phòng (chưa ghi lần nạp)' : ''}
            </span>
          </dd>
          <dt className="text-stone-500">Vietcombank 1 USD</dt>
          <dd className="tabular-nums" data-testid="fx-rate">
            {r.rate ? formatVnd(r.rate) : 'Chưa có'}
            {r.costSource === 'TOPUP' && r.deviationPercent ? (
              <span className={Math.abs(Number(r.deviationPercent)) > 5 ? 'ml-2 text-red-700' : 'ml-2 text-stone-500'} data-testid="fx-deviation">
                lần nạp lệch {Number(r.deviationPercent) > 0 ? '+' : ''}
                {r.deviationPercent.replace('.', ',')}%
              </span>
            ) : null}
          </dd>
          <dt className="text-stone-500">Cập nhật lúc</dt>
          <dd className={r.stale ? 'text-red-700' : ''}>
            {formatDate(r.at)} {r.source ? `· ${r.source}` : ''}{' '}
            {r.stale && r.rate ? (r.costSource === 'TOPUP' ? '· quá 7 ngày (chỉ để đối chiếu, vẫn nhận đơn)' : '· quá 7 ngày, đang ngừng nhận đơn') : ''}
          </dd>
          {r.lastError ? (
            <>
              <dt className="text-stone-500">Lỗi gần nhất</dt>
              <dd className="text-red-700">{r.lastError}</dd>
            </>
          ) : null}
        </dl>
      ) : null}
      <p className="mt-3 text-sm text-stone-500">Vietcombank (giá bán) tự cập nhật mỗi 6 giờ, dùng để đối chiếu; khi chưa ghi lần nạp smm17 thì dùng tính giá vốn. Giá bán cho khách không tự đổi; gói có giá vốn vượt giá bán sẽ tự ngừng bán.</p>
      <details className="mt-3 text-sm">
        <summary className="cursor-pointer text-stone-700">Nhập tay tỷ giá Vietcombank</summary>
        <form onSubmit={submit} className="mt-3 flex flex-col gap-3">
          <Field label="1 USD bằng bao nhiêu đồng" inputMode="decimal" placeholder="VD 26.520" value={rate} onChange={(e) => setRate(e.target.value)} />
          <Field label="Lý do đổi tỷ giá" value={reason} onChange={(e) => setReason(e.target.value)} />
          <Checkbox label="Tôi xác nhận tỷ giá này đúng" checked={confirmed} onChange={setConfirmed} />
          <Button type="submit" disabled={!rate.trim() || !reason.trim() || !confirmed || save.isPending}>Lưu tỷ giá</Button>
          <ErrorNote error={save.error} />
        </form>
      </details>
    </Card>
  )
}
