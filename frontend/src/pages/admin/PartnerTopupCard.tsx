import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { partnerApi, type PartnerTopupResult } from '../../api/endpoints'
import { Button, Card, ConfirmDialog, Empty, ErrorNote, Field, Pagination } from '../../components/ui'
import { td, th } from '../../components/table'
import { formatDate, formatVnd, parseVndAmount } from '../../lib/format'

/** Số USD admin nhập: dấu phẩy hoặc chấm thập phân, tối đa 6 số lẻ. "1,887" -> "1.887". */
function parseUsd(input: string): string | null {
  const s = input.trim().replace(/\s|usd|\$/gi, '').replace(',', '.')
  return /^\d+(\.\d{1,6})?$/.test(s) && Number(s) > 0 ? s : null
}

/** Chỉ để xem trước; server tính lại chính xác (VNĐ / USD, làm tròn LÊN 0,01đ). */
function previewRate(vnd: string, usd: string): number {
  return Math.ceil((Number(vnd) / Number(usd)) * 100) / 100
}

function formatPercent(p: number | string): string {
  const n = typeof p === 'string' ? Number(p) : p
  return `${n > 0 ? '+' : ''}${n.toFixed(2).replace('.', ',')}%`
}

/**
 * Ghi lần nạp tiền vào smm17. Tỷ giá lần nạp gần nhất thành tỷ giá tính giá vốn và quy số dư ra VNĐ.
 * Chỉ thêm, không sửa, không xoá: ghi sai thì ghi lần mới kèm ghi chú.
 */
export function PartnerTopupCard() {
  const qc = useQueryClient()
  const [vndInput, setVndInput] = useState('')
  const [usdInput, setUsdInput] = useState('')
  const [open, setOpen] = useState(false)
  const [page, setPage] = useState(0)
  const [done, setDone] = useState<PartnerTopupResult | null>(null)
  const fx = useQuery({ queryKey: ['admin', 'exchange-rate'], queryFn: partnerApi.exchangeRate })
  const list = useQuery({ queryKey: ['admin', 'partner-topups', page], queryFn: () => partnerApi.topups(page) })

  const vnd = parseVndAmount(vndInput)
  const usd = parseUsd(usdInput)
  const rate = vnd && usd ? previewRate(vnd, usd) : null
  const bank = fx.data?.rate ? Number(fx.data.rate) : null
  const deviation = rate !== null && bank ? ((rate - bank) / bank) * 100 : null
  const far = deviation !== null && Math.abs(deviation) > 5

  const save = useMutation({
    mutationFn: (note: string) => partnerApi.recordTopup(vnd ?? '', usd ?? '', note),
    onSuccess: (r) => {
      setOpen(false)
      setVndInput('')
      setUsdInput('')
      setPage(0)
      setDone(r)
      qc.setQueryData(['admin', 'exchange-rate'], r.exchangeRate)
      return qc.invalidateQueries({ queryKey: ['admin'] })
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (!vnd || !usd) return
    save.reset()
    setDone(null)
    setOpen(true)
  }

  return (
    <Card title="Lần nạp smm17" className="lg:col-span-2">
      <p className="mb-3 text-sm text-stone-500">
        Mỗi lần nạp tiền vào smm17, ghi số tiền đã trả và số USD nhận được. Tỷ giá của lần nạp gần nhất dùng để tính giá vốn và quy số dư đối tác ra VNĐ.
        Giá bán cho khách không tự đổi; gói có giá vốn vượt giá bán sẽ tự ngừng bán.
      </p>
      <form onSubmit={submit} className="flex flex-wrap items-end gap-3">
        <Field label="Số tiền đã trả (đ)" inputMode="decimal" placeholder="VD 50.000" value={vndInput} onChange={(e) => setVndInput(e.target.value)} className="w-44" />
        <Field label="Số USD nhận được" inputMode="decimal" placeholder="VD 1,887" value={usdInput} onChange={(e) => setUsdInput(e.target.value)} className="w-40" />
        <Button type="submit" disabled={!vnd || !usd || save.isPending}>
          Ghi lần nạp
        </Button>
      </form>
      {vndInput.trim() && !vnd ? <p className="mt-2 text-sm text-red-700">Số tiền không hợp lệ (VD 50.000 hoặc 50.000,5)</p> : null}
      {usdInput.trim() && !usd ? <p className="mt-2 text-sm text-red-700">Số USD không hợp lệ (lớn hơn 0, tối đa 6 số lẻ)</p> : null}
      {rate !== null ? (
        <p className="mt-2 text-sm text-stone-600" data-testid="topup-preview">
          Tỷ giá lần nạp ≈ {formatVnd(rate.toFixed(2))}/USD
          {deviation !== null ? <span className={far ? 'text-red-700' : ''}> · lệch Vietcombank {formatPercent(deviation)}</span> : null}
        </p>
      ) : null}
      {done ? (
        <p className="mt-2 text-sm text-emerald-800" data-testid="topup-done">
          Đã ghi. Tỷ giá giá vốn: {formatVnd(done.topup.rate)}/USD.
          {done.stoppedPackages > 0 ? ` ${done.stoppedPackages} gói bị ngừng bán vì giá vốn vượt giá bán.` : ''}
        </p>
      ) : null}

      <ErrorNote error={list.error} />
      {list.data && list.data.items.length === 0 ? <Empty>Chưa ghi lần nạp nào: giá vốn đang tính theo Vietcombank + 1%</Empty> : null}
      {list.data && list.data.items.length > 0 ? (
        <>
          <div className="-mx-4 mt-4 overflow-x-auto">
            <table className="w-full">
              <thead className="border-b border-stone-200">
                <tr>
                  <th className={th}>Thời gian</th>
                  <th className={`${th} text-right`}>Đã trả</th>
                  <th className={`${th} text-right`}>Nhận được</th>
                  <th className={`${th} text-right`}>Tỷ giá</th>
                  <th className={th}>Ghi chú</th>
                  <th className={th}>Người ghi</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100" data-testid="partner-topups">
                {list.data.items.map((t) => (
                  <tr key={t.id}>
                    <td className={`${td} whitespace-nowrap text-stone-500 tabular-nums`}>{formatDate(t.createdAt)}</td>
                    <td className={`${td} text-right tabular-nums`}>{formatVnd(t.vndAmount)}</td>
                    <td className={`${td} text-right tabular-nums`}>{t.usdAmount.replace('.', ',')} USD</td>
                    <td className={`${td} text-right tabular-nums`}>{formatVnd(t.rate)}</td>
                    <td className={td}>{t.note}</td>
                    <td className={td}>{t.createdBy ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={setPage} />
        </>
      ) : null}

      <ConfirmDialog
        open={open}
        title="Ghi lần nạp smm17"
        confirmLabel="Ghi lần nạp"
        requireReason
        reasonLabel="Ghi chú"
        pending={save.isPending}
        error={save.error}
        onConfirm={(note) => save.mutate(note)}
        onClose={() => setOpen(false)}
        description={
          <div className="flex flex-col gap-1">
            <span>
              Đã trả <strong>{formatVnd(vnd)}</strong>, nhận <strong>{usd?.replace('.', ',')} USD</strong>.
            </span>
            {rate !== null ? <span>Tỷ giá giá vốn mới ≈ {formatVnd(rate.toFixed(2))}/USD. Lần nạp đã ghi không sửa hay xoá được.</span> : null}
            {far && deviation !== null ? (
              <span className="text-red-700" data-testid="topup-far">
                Lệch Vietcombank {formatPercent(deviation)} (quá 5%). Kiểm tra lại số tiền và số USD trước khi ghi.
              </span>
            ) : null}
          </div>
        }
      />
    </Card>
  )
}
