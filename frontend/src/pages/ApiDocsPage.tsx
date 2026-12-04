import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiKeyApi } from '../api/endpoints'
import { useAuth } from '../auth/useAuth'
import { Button, Card, ErrorNote, Modal, PageTitle, Status } from '../components/ui'
import { td, th } from '../components/table'
import { formatDate } from '../lib/format'

type Param = [name: string, description: string]

function Code({ children }: { children: string }) {
  return (
    <pre className="overflow-x-auto rounded-lg bg-stone-100 p-4 font-mono text-[13px] leading-relaxed text-stone-800" tabIndex={0}>
      {children}
    </pre>
  )
}

function Table({ head, rows }: { head: [string, string]; rows: Param[] }) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full">
        <thead className="border-b border-stone-200">
          <tr>
            <th className={`${th} sm:w-40`}>{head[0]}</th>
            <th className={th}>{head[1]}</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-stone-100">
          {rows.map(([name, description]) => (
            <tr key={name}>
              <td className={`${td} font-mono text-[13px]`}>{name}</td>
              <td className={`${td} break-words [overflow-wrap:anywhere] text-stone-600`}>{description}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

interface ActionDoc {
  id: string
  title: string
  params: Param[]
  note?: ReactNode
  response: string
}

const ACTIONS: ActionDoc[] = [
  {
    id: 'services',
    title: 'Danh sách dịch vụ',
    params: [['action', 'services']],
    note: 'rate là giá VND cho 1000 đơn vị, theo cấp tài khoản của bạn.',
    response: `[
  {
    "service": 12,
    "name": "View TikTok - Gói nhanh",
    "type": "Default",
    "category": "TikTok - View",
    "rate": "50.00",
    "min": "100",
    "max": "100000",
    "refill": true,
    "cancel": false
  }
]`,
  },
  {
    id: 'add',
    title: 'Đặt đơn',
    params: [
      ['action', 'add'],
      ['service', 'Mã dịch vụ'],
      ['link', 'Link http(s), tối đa 500 ký tự'],
      ['quantity', 'Số lượng (dịch vụ loại Default)'],
      ['comments', 'Chỉ dùng và bắt buộc với loại Custom Comments: mỗi dòng 1 bình luận, số lượng = số dòng'],
      ['request_id', 'Tuỳ chọn, nên dùng. Mã đơn bên bạn: tối đa 64 ký tự A-Z a-z 0-9 _ -'],
    ],
    note: 'Nếu mất kết nối và không rõ kết quả, gửi lại với cùng request_id: bạn nhận lại mã đơn cũ, không bị trừ tiền lần hai. Không có request_id thì mỗi lần gửi là một đơn mới.',
    response: `{ "order": 1024 }`,
  },
  {
    id: 'status',
    title: 'Trạng thái một đơn',
    params: [
      ['action', 'status'],
      ['order', 'Mã đơn'],
    ],
    note: 'charge là tiền đã trừ, đã bớt phần hoàn lại.',
    response: `{
  "charge": "50.00",
  "start_count": "120",
  "status": "In progress",
  "remains": "400",
  "currency": "VND"
}`,
  },
  {
    id: 'multi-status',
    title: 'Trạng thái nhiều đơn',
    params: [
      ['action', 'status'],
      ['orders', 'Các mã đơn cách nhau bằng dấu phẩy, tối đa 100'],
    ],
    response: `{
  "1024": {
    "charge": "50.00",
    "start_count": "120",
    "status": "Completed",
    "remains": "0",
    "currency": "VND"
  },
  "9": { "error": "Incorrect order ID" }
}`,
  },
  {
    id: 'balance',
    title: 'Số dư',
    params: [['action', 'balance']],
    response: `{ "balance": "150000.00", "currency": "VND" }`,
  },
  {
    id: 'refill',
    title: 'Yêu cầu bảo hành',
    params: [
      ['action', 'refill'],
      ['order', 'Mã đơn Completed hoặc Partial của dịch vụ có refill = true'],
    ],
    note: 'Sau một lần được nhận, đơn đó bảo hành lại được sau 24 giờ.',
    response: `{ "refill": 31 }`,
  },
  {
    id: 'refill-status',
    title: 'Trạng thái bảo hành',
    params: [
      ['action', 'refill_status'],
      ['refill', 'Mã bảo hành'],
      ['refills', 'Hoặc nhiều mã cách nhau bằng dấu phẩy, tối đa 100'],
    ],
    response: `{ "status": "Completed" }`,
  },
]

const STATUSES: Param[] = [
  ['Pending', 'Đã nhận, chờ xử lý'],
  ['In progress', 'Đang chạy'],
  ['Processing', 'Đang kiểm tra'],
  ['Completed', 'Hoàn thành'],
  ['Partial', 'Chạy thiếu, phần thiếu đã hoàn vào ví'],
  ['Canceled', 'Đã huỷ, đã hoàn toàn bộ vào ví'],
]

const ERRORS: Param[] = [
  ['HTTP 200 + error', 'Yêu cầu bị từ chối, ví "Not enough funds on balance". Không tạo đơn, không trừ tiền.'],
  ['HTTP 429', 'Quá 60 lần gọi mỗi phút. Chờ sang phút sau rồi gọi lại.'],
  ['HTTP 400', 'Tham số đặt trên URL. Chỉ gửi trong body của POST.'],
  ['HTTP 5xx / timeout', 'Không rõ kết quả. Gửi lại với cùng request_id hoặc kiểm tra đơn trên web trước.'],
]

export function ApiDocsPage() {
  const { session } = useAuth()
  const url = `${window.location.origin}/api/v2`
  return (
    <div className="mx-auto max-w-5xl">
      <PageTitle sub="Đặt đơn và theo dõi đơn tự động, theo chuẩn SMM API v2. Không có lệnh huỷ đơn.">Tài liệu API</PageTitle>
      <div className="flex flex-col gap-4">
        {session ? (
          <KeyCard />
        ) : (
          <Card title="API key">
            <p className="text-sm text-stone-600">
              <Link to="/dang-nhap" state={{ from: '/api-docs' }} className="text-accent hover:underline">
                Đăng nhập
              </Link>{' '}
              để tạo API key. Tài khoản cần được cấp quyền API, hãy liên hệ hỗ trợ.
            </p>
          </Card>
        )}
        <Card title="Thông tin chung">
          <Table
            head={['Mục', 'Giá trị']}
            rows={[
              ['Method', 'POST'],
              ['URL', url],
              ['Content-Type', 'application/x-www-form-urlencoded'],
              ['Phản hồi', 'JSON'],
              ['key', 'API key của bạn, bắt buộc ở mọi lời gọi'],
            ]}
          />
          <p className="mt-4 mb-2 text-sm text-stone-600">Ví dụ:</p>
          <Code>{`curl ${url} \\
  --data-urlencode "key=API_KEY" \\
  -d "action=add" -d "service=12" -d "quantity=1000" \\
  --data-urlencode "link=https://www.tiktok.com/@ten/video/1" \\
  -d "request_id=don-0001"`}</Code>
        </Card>
        {ACTIONS.map((a) => (
          <section key={a.id} data-testid={`api-${a.id}`}>
            <Card title={a.title}>
              <div className="flex flex-col gap-4">
                <Table head={['Tham số', 'Mô tả']} rows={a.params} />
                {a.note ? <p className="max-w-3xl text-sm text-stone-600">{a.note}</p> : null}
                <div>
                  <p className="mb-2 text-sm font-medium text-stone-700">Phản hồi mẫu</p>
                  <Code>{a.response}</Code>
                </div>
              </div>
            </Card>
          </section>
        ))}
        <Card title="Trạng thái đơn">
          <Table head={['Giá trị', 'Ý nghĩa']} rows={STATUSES} />
        </Card>
        <Card title="Lỗi">
          <Table head={['Phản hồi', 'Ý nghĩa']} rows={ERRORS} />
          <div className="mt-4">
            <Code>{`{ "error": "Invalid API key" }`}</Code>
          </div>
        </Card>
      </div>
    </div>
  )
}

function KeyCard() {
  const qc = useQueryClient()
  const [confirm, setConfirm] = useState<'replace' | 'revoke' | null>(null)
  const [copied, setCopied] = useState(false)
  const q = useQuery({ queryKey: ['me', 'api-key'], queryFn: apiKeyApi.view })
  const refresh = () => qc.invalidateQueries({ queryKey: ['me', 'api-key'] })
  // gcTime 0: key gốc không nằm lại trong cache sau khi rời trang.
  const generate = useMutation({ mutationFn: apiKeyApi.generate, gcTime: 0, onSuccess: () => setConfirm(null), onSettled: refresh })
  const revoke = useMutation({
    mutationFn: apiKeyApi.revoke,
    onSuccess: () => {
      generate.reset()
      setConfirm(null)
    },
    onSettled: refresh,
  })
  const v = q.data
  const create = () => {
    setCopied(false)
    generate.mutate()
  }
  const ask = (c: 'replace' | 'revoke') => {
    revoke.reset()
    setConfirm(c)
  }
  const key = generate.data?.key
  return (
    <Card title="API key">
      <ErrorNote error={q.error} />
      {v ? (
        <div className="flex flex-col items-start gap-3 text-sm" data-testid="api-key-card">
          {v.enabled ? <Status tone="success">API đang hoạt động</Status> : <Status tone="neutral">API đang tạm tắt</Status>}
          {!v.allowed ? <p className="text-stone-600">Tài khoản chưa được cấp quyền API. Vui lòng liên hệ hỗ trợ.</p> : null}
          {key ? (
            <div className="w-full rounded-lg border border-stone-200 p-4">
              <p className="mb-2 font-medium">Key chỉ hiện một lần, hãy lưu lại ngay:</p>
              <code className="block break-all font-mono text-[13px]" data-testid="api-key">
                {key}
              </code>
              <Button
                size="sm"
                variant="secondary"
                className="mt-3"
                onClick={() =>
                  navigator.clipboard?.writeText(key).then(
                    () => setCopied(true),
                    () => setCopied(false),
                  )
                }
              >
                {copied ? 'Đã sao chép' : 'Sao chép'}
              </Button>
            </div>
          ) : v.hint ? (
            <p className="text-stone-600">
              Key hiện tại: <span className="font-mono">…{v.hint}</span>
              {v.createdAt ? `, tạo lúc ${formatDate(v.createdAt)}` : ''}
            </p>
          ) : null}
          {!confirm ? <ErrorNote error={generate.error} /> : null}
          {v.allowed ? (
            <div className="flex flex-wrap gap-2">
              <Button disabled={generate.isPending} onClick={() => (v.hint ? ask('replace') : create())}>
                {v.hint ? 'Tạo lại key' : 'Tạo key'}
              </Button>
              {v.hint ? (
                <Button variant="danger" onClick={() => ask('revoke')}>
                  Xoá key
                </Button>
              ) : null}
            </div>
          ) : null}
          <p className="text-stone-500">Ai có key đều đặt được đơn bằng tiền trong ví của bạn. Không đặt key trong mã chạy trên trình duyệt.</p>
        </div>
      ) : null}
      <Modal open={confirm !== null} title={confirm === 'revoke' ? 'Xoá API key' : 'Tạo lại API key'} onClose={() => setConfirm(null)}>
        <p className="text-sm text-stone-600">Key hiện tại ngừng hoạt động ngay. Hệ thống đang dùng key này sẽ không gọi được API.</p>
        <ErrorNote error={confirm === 'revoke' ? revoke.error : generate.error} />
        <div className="flex justify-end gap-2">
          <Button variant="secondary" onClick={() => setConfirm(null)}>
            Huỷ
          </Button>
          <Button variant="danger" disabled={revoke.isPending || generate.isPending} onClick={() => (confirm === 'revoke' ? revoke.mutate() : create())}>
            Xác nhận
          </Button>
        </div>
      </Modal>
    </Card>
  )
}
