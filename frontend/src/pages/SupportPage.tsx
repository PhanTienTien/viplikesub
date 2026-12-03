import { useState, type ReactNode } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { siteApi, supportApi, type SupportOrder } from '../api/endpoints'
import { Button, Card, Empty, ErrorNote, Modal, PageTitle, Pagination, Status, TextArea } from '../components/ui'
import { fieldError, td, th } from '../components/table'
import { formatDate, formatVnd } from '../lib/format'
import { orderStatus, supportState } from '../lib/labels'

function Contact() {
  const q = useQuery({ queryKey: ['site'], queryFn: siteApi.info, staleTime: 5 * 60_000 })
  const s = q.data
  const none = <span className="text-stone-500">Đang cập nhật</span>
  const rows: { label: string; value: ReactNode }[] = [
    { label: 'Điện thoại', value: s?.phone ? <a className="hover:underline" href={`tel:${s.phone.replace(/[^0-9+]/g, '')}`}>{s.phone}</a> : none },
    { label: 'Zalo', value: s?.zalo || none },
    { label: 'Email', value: s?.email ? <a className="hover:underline" href={`mailto:${s.email}`}>{s.email}</a> : none },
    { label: 'Kênh khác', value: s?.supportUrl ? <a className="text-accent hover:underline" href={s.supportUrl} target="_blank" rel="noreferrer noopener">Mở kênh hỗ trợ</a> : none },
  ]
  return (
    <Card title="Liên hệ" className="mb-6">
      <ErrorNote error={q.error} />
      {s ? (
        <dl className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4" data-testid="support-contact">
          {rows.map((r) => (
            <div key={r.label} className="min-w-0">
              <dt className="text-xs text-stone-500">{r.label}</dt>
              <dd className="mt-1 break-words text-sm text-stone-900">{r.value}</dd>
            </div>
          ))}
        </dl>
      ) : null}
    </Card>
  )
}

function RequestCell({ order, onSend }: { order: SupportOrder; onSend: (o: SupportOrder) => void }) {
  const r = order.request
  return (
    <div className="flex flex-col items-start gap-2">
      {r ? <p className="whitespace-pre-line break-words">{r.message}</p> : null}
      {r?.reply ? <p className="whitespace-pre-line break-words text-stone-600">Trả lời: {r.reply}</p> : null}
      {r?.state !== 'OPEN' ? (
        <Button size="sm" variant="secondary" onClick={() => onSend(order)}>
          {r ? 'Gửi yêu cầu mới' : 'Gửi yêu cầu'}
        </Button>
      ) : null}
    </div>
  )
}

function StatusCell({ order }: { order: SupportOrder }) {
  return (
    <div className="flex flex-col items-start gap-1">
      <Status tone={orderStatus[order.status].tone}>{orderStatus[order.status].label}</Status>
      {order.refunded && order.refunded !== '0.00' ? <span className="text-xs text-emerald-700 tabular-nums">Đã hoàn {formatVnd(order.refunded)}</span> : null}
      {order.request ? <span className="text-xs text-stone-500">Yêu cầu: {supportState[order.request.state].label.toLowerCase()}</span> : null}
    </div>
  )
}

export function SupportPage() {
  const qc = useQueryClient()
  const [page, setPage] = useState(0)
  const [target, setTarget] = useState<SupportOrder | null>(null)
  const [message, setMessage] = useState('')
  const q = useQuery({ queryKey: ['support', 'orders', page], queryFn: () => supportApi.orders(page), refetchInterval: 30_000 })
  const send = useMutation({
    mutationFn: (o: SupportOrder) => supportApi.create(o.orderId, message.trim()),
    onSuccess: () => setTarget(null),
    onSettled: () => qc.invalidateQueries({ queryKey: ['support'] }),
  })
  const open = (o: SupportOrder) => {
    send.reset()
    setMessage('')
    setTarget(o)
  }
  const items = q.data?.items ?? []
  return (
    <>
      <PageTitle sub="Đơn chưa hoàn thành của bạn. Gửi yêu cầu nếu bạn cần chúng tôi xem xét đơn.">Hỗ trợ</PageTitle>
      <Contact />
      <Card title="Đơn chưa thành công">
        <ErrorNote error={q.error} />
        {q.data && items.length === 0 ? <Empty>Không có đơn nào cần xem xét</Empty> : null}
        {items.length > 0 && q.data ? (
          <>
            <ul className="-mx-4 divide-y divide-stone-100 sm:hidden">
              {items.map((o) => (
                <li key={o.orderId} className="flex flex-col gap-2 px-4 py-3 text-sm" data-testid={`support-card-${o.orderId}`}>
                  <p className="font-medium tabular-nums">
                    Đơn #{o.orderId} <span className="font-normal text-stone-500">· Mã dịch vụ {o.packageId}</span>
                  </p>
                  <p className="text-xs text-stone-500">{o.productName}</p>
                  <StatusCell order={o} />
                  <RequestCell order={o} onSend={open} />
                </li>
              ))}
            </ul>
            <div className="-mx-4 hidden overflow-x-auto sm:block">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Mã dịch vụ</th>
                    <th className={th}>Mã đơn hàng</th>
                    <th className={th}>Yêu cầu</th>
                    <th className={th}>Trạng thái</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {items.map((o) => (
                    <tr key={o.orderId} data-testid={`support-row-${o.orderId}`}>
                      <td className={`${td} max-w-64`}>
                        <span className="tabular-nums">{o.packageId}</span>
                        <p className="truncate text-xs text-stone-500" title={o.productName}>
                          {o.productName}
                        </p>
                      </td>
                      <td className={`${td} whitespace-nowrap tabular-nums`}>
                        #{o.orderId}
                        <p className="text-xs text-stone-500">{formatDate(o.createdAt)}</p>
                      </td>
                      <td className={`${td} max-w-96`}>
                        <RequestCell order={o} onSend={open} />
                      </td>
                      <td className={td}>
                        <StatusCell order={o} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={q.data.page} size={q.data.size} total={q.data.total} onPage={setPage} />
          </>
        ) : null}
      </Card>
      <Modal open={target !== null} title={`Yêu cầu hỗ trợ đơn #${target?.orderId ?? ''}`} onClose={() => setTarget(null)}>
        <form
          className="flex flex-col gap-4"
          onSubmit={(e) => {
            e.preventDefault()
            if (target) send.mutate(target)
          }}
        >
          <TextArea label="Nội dung (tối đa 500 ký tự)" value={message} onChange={setMessage} error={message.trim().length > 500 ? 'Tối đa 500 ký tự' : fieldError(send.error, 'message')} />
          <ErrorNote error={send.error} />
          <div className="flex justify-end gap-2">
            <Button type="button" variant="secondary" onClick={() => setTarget(null)}>
              Đóng
            </Button>
            <Button type="submit" disabled={send.isPending || !message.trim() || message.trim().length > 500}>
              {send.isPending ? 'Đang gửi…' : 'Gửi'}
            </Button>
          </div>
        </form>
      </Modal>
    </>
  )
}
