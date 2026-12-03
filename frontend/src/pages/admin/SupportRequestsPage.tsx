import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminSupportApi, type SupportRow, type SupportState } from '../../api/endpoints'
import { Button, Card, Checkbox, ConfirmDialog, Empty, ErrorNote, PageTitle, Pagination, Select, Status } from '../../components/ui'
import { fieldError, td, th } from '../../components/table'
import { formatDate } from '../../lib/format'
import { orderStatus, submissionState, supportState } from '../../lib/labels'
import { ApiError } from '../../api/client'

export function SupportRequestsPage() {
  const qc = useQueryClient()
  const [state, setState] = useState<SupportState | ''>('OPEN')
  const [page, setPage] = useState(0)
  const [target, setTarget] = useState<SupportRow | null>(null)
  const [confirmed, setConfirmed] = useState(false)
  const [needConfirm, setNeedConfirm] = useState(false)
  const list = useQuery({
    queryKey: ['admin', 'support', state, page],
    queryFn: () => adminSupportApi.list(state || undefined, page),
    refetchInterval: 30_000,
  })
  const resolve = useMutation({
    mutationFn: ({ row, reply }: { row: SupportRow; reply: string }) => adminSupportApi.resolve(row.id, reply),
    onSuccess: () => setTarget(null),
    onSettled: () => qc.invalidateQueries({ queryKey: ['admin', 'support'] }),
  })
  const replyError = fieldError(resolve.error, 'reply')
  return (
    <>
      <PageTitle sub="Yêu cầu xem xét đơn của khách. Hoàn tiền, gắn mã hoặc gửi lại thực hiện ở trang Đơn cần kiểm tra. Trạng thái smm17 lấy từ lần đồng bộ gần nhất.">
        Hỗ trợ
      </PageTitle>
      <Card>
        <div className="mb-4 w-56">
          <Select
            label="Trạng thái yêu cầu"
            value={state}
            onChange={(v) => {
              setPage(0)
              setState(v as SupportState | '')
            }}
          >
            <option value="">Tất cả</option>
            {(Object.keys(supportState) as SupportState[]).map((s) => (
              <option key={s} value={s}>
                {supportState[s].label}
              </option>
            ))}
          </Select>
        </div>
        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Không có yêu cầu phù hợp</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Mã dịch vụ</th>
                    <th className={th}>Mã đơn hàng</th>
                    <th className={th}>Yêu cầu</th>
                    <th className={th}>Trạng thái</th>
                    <th className={th}>Trạng thái smm17</th>
                    <th className={th}>Thao tác</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {list.data.items.map((r) => (
                    <tr key={r.id} data-testid={`support-request-${r.orderId}`}>
                      <td className={`${td} max-w-56`}>
                        <span className="tabular-nums">{r.packageId}</span>
                        <p className="text-xs text-stone-500 tabular-nums">smm17: {r.partnerServiceId ?? '—'}</p>
                        <p className="truncate text-xs text-stone-500" title={r.productName}>
                          {r.productName}
                        </p>
                      </td>
                      <td className={`${td} max-w-56`}>
                        <span className="tabular-nums">#{r.orderId}</span> <span className="text-stone-500">{r.username}</span>
                        <p className="text-xs text-stone-500 tabular-nums">smm17: {r.partnerOrderId ?? 'Chưa có'}</p>
                        <p className="truncate text-xs text-stone-500" title={r.link}>
                          {r.link}
                        </p>
                      </td>
                      <td className={`${td} min-w-56 max-w-96`}>
                        <p className="whitespace-pre-line break-words">{r.message}</p>
                        <p className="text-xs text-stone-500 tabular-nums">{formatDate(r.createdAt)}</p>
                        {r.reply ? <p className="mt-1 whitespace-pre-line break-words text-stone-600">Trả lời: {r.reply}</p> : null}
                      </td>
                      <td className={td}>
                        <Status tone={supportState[r.state].tone}>{supportState[r.state].label}</Status>
                        <p className="text-xs whitespace-nowrap text-stone-500">Đơn: {orderStatus[r.orderStatus].label}</p>
                      </td>
                      <td className={`${td} min-w-48`} data-testid={`partner-status-${r.orderId}`}>
                        {r.partnerStatus ?? 'Chưa có'}
                        {r.partnerStatusAt ? <p className="text-xs text-stone-500 tabular-nums">lúc {formatDate(r.partnerStatusAt)}</p> : null}
                        {r.lastSyncedAt ? <p className="text-xs text-stone-500 tabular-nums">Đồng bộ cuối {formatDate(r.lastSyncedAt)}</p> : null}
                        <p className="text-xs text-stone-500">Gửi đơn: {r.submissionState ? submissionState[r.submissionState] : '—'}</p>
                        {r.lastError ? <p className="text-xs break-words text-stone-500">Lỗi gần nhất: {r.lastError}</p> : null}
                      </td>
                      <td className={td}>
                        {r.state === 'OPEN' ? (
                          <Button
                            size="sm"
                            variant="secondary"
                            onClick={() => {
                              resolve.reset()
                              setConfirmed(false)
                              setNeedConfirm(false)
                              setTarget(r)
                            }}
                          >
                            Trả lời
                          </Button>
                        ) : null}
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
        open={target !== null}
        title={`Trả lời yêu cầu đơn #${target?.orderId ?? ''}`}
        description="Khách đọc được nội dung này, không nêu tên đối tác. Trả lời xong yêu cầu sẽ đóng; trạng thái đơn và ví không thay đổi."
        confirmLabel="Trả lời và đóng"
        requireReason
        reasonLabel="Nội dung trả lời"
        pending={resolve.isPending}
        error={replyError ? new ApiError(400, 'validation', replyError, {}) : resolve.error}
        onConfirm={(reply) => {
          if (!confirmed) setNeedConfirm(true)
          else if (target) resolve.mutate({ row: target, reply })
        }}
        onClose={() => setTarget(null)}
      >
        <Checkbox label="Tôi đã kiểm tra đơn này" checked={confirmed} onChange={setConfirmed} />
        {needConfirm && !confirmed ? <p className="text-sm text-red-700">Vui lòng xác nhận đã kiểm tra đơn</p> : null}
      </ConfirmDialog>
    </>
  )
}
