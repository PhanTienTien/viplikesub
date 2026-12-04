import { useState, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiKeyApi } from '../api/endpoints'
import { useAuth } from '../auth/useAuth'
import { Button, Card, ErrorNote, Modal, PageTitle, Select, Status } from '../components/ui'
import { td, th } from '../components/table'
import { formatDate } from '../lib/format'

type Row = [name: string, description: string]

function Code({ children }: { children: string }) {
  return (
    <pre className="overflow-x-auto rounded-lg bg-stone-100 p-4 font-mono text-[13px] leading-relaxed text-stone-800" tabIndex={0}>
      {children}
    </pre>
  )
}

function Table({ head, rows }: { head: Row; rows: Row[] }) {
  return (
    <div className="overflow-hidden rounded-lg border border-stone-200">
      <table className="w-full table-fixed">
        <thead className="border-b border-stone-200 bg-stone-50">
          <tr>
            <th className={`${th} w-2/5`}>{head[0]}</th>
            <th className={th}>{head[1]}</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-stone-100">
          {rows.map(([name, description]) => (
            <tr key={name}>
              <td className={`${td} break-words`}>{name}</td>
              <td className={`${td} break-words text-stone-600`}>{description}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

interface Section {
  id: string
  title: string
  action: string
  params: Row[]
  note?: string
  response: string
}

const KEY: Row = ['key', 'API Key']

const SECTIONS: Section[] = [
  {
    id: 'services',
    title: 'Services',
    action: 'services',
    params: [],
    note: 'rate là giá VND cho 1000 đơn vị, theo cấp tài khoản của bạn.',
    response: `[
    {
        "service": 1,
        "name": "View TikTok - Gói nhanh",
        "type": "Default",
        "category": "TikTok - View",
        "rate": "50.00",
        "min": "100",
        "max": "100000",
        "refill": true,
        "cancel": false
    },
    {
        "service": 2,
        "name": "Bình luận Facebook",
        "type": "Custom Comments",
        "category": "Facebook - Bình luận",
        "rate": "400000.00",
        "min": "10",
        "max": "1500",
        "refill": false,
        "cancel": false
    }
]`,
  },
  {
    id: 'add',
    title: 'Add order',
    action: 'add',
    params: [],
    note: 'Khi mất kết nối và không rõ kết quả, gửi lại với cùng request_id: bạn nhận lại mã đơn cũ, không bị trừ tiền lần hai. Không có request_id thì mỗi lần gửi là một đơn mới.',
    response: `{
    "order": 99999
}`,
  },
  {
    id: 'status',
    title: 'Order status',
    action: 'status',
    params: [['order', 'Mã đơn']],
    note: 'Status: Pending (chờ xử lý), Processing (đang kiểm tra), In progress (đang chạy), Completed (hoàn thành), Partial (chạy thiếu, phần thiếu đã hoàn vào ví), Canceled (đã huỷ, đã hoàn toàn bộ). charge là tiền đã trừ, đã bớt phần hoàn lại.',
    response: `{
    "charge": "50.00",
    "start_count": "168",
    "status": "Completed",
    "remains": "0",
    "currency": "VND"
}`,
  },
  {
    id: 'multi-status',
    title: 'Multiple orders status',
    action: 'status',
    params: [['orders', 'Các mã đơn cách nhau bằng dấu phẩy (VD: 123,456,789), tối đa 100']],
    response: `{
    "123": {
        "charge": "30.00",
        "start_count": "3572",
        "status": "Partial",
        "remains": "400",
        "currency": "VND"
    },
    "456": {
        "error": "Incorrect order ID"
    },
    "789": {
        "charge": "50.00",
        "start_count": "234",
        "status": "In progress",
        "remains": "10",
        "currency": "VND"
    }
}`,
  },
  {
    id: 'refill',
    title: 'Create refill',
    action: 'refill',
    params: [['order', 'Mã đơn Completed hoặc Partial của dịch vụ có refill = true']],
    note: 'Sau một lần được nhận, đơn đó bảo hành lại được sau 24 giờ.',
    response: `{
    "refill": 1
}`,
  },
  {
    id: 'multi-refill',
    title: 'Create multiple refill',
    action: 'refill',
    params: [['orders', 'Các mã đơn cách nhau bằng dấu phẩy (VD: 123,456), tối đa 10']],
    note: 'Đơn lỗi không ảnh hưởng các đơn còn lại.',
    response: `[
    {
        "order": 123,
        "refill": 1
    },
    {
        "order": 456,
        "refill": {
            "error": "Incorrect order ID"
        }
    }
]`,
  },
  {
    id: 'refill-status',
    title: 'Refill status',
    action: 'refill_status',
    params: [['refill', 'Mã bảo hành']],
    note: 'Status: Pending, Processing, In progress, Completed, Rejected, Canceled, Error.',
    response: `{
    "status": "Completed"
}`,
  },
  {
    id: 'multi-refill-status',
    title: 'Multiple refill status',
    action: 'refill_status',
    params: [['refills', 'Các mã bảo hành cách nhau bằng dấu phẩy (VD: 123,456,789), tối đa 100']],
    response: `[
    {
        "refill": 1,
        "status": "Completed"
    },
    {
        "refill": 2,
        "status": "Rejected"
    },
    {
        "refill": 3,
        "status": {
            "error": "Incorrect refill ID"
        }
    }
]`,
  },
  {
    id: 'balance',
    title: 'Balance',
    action: 'balance',
    params: [],
    response: `{
    "balance": "150000.00",
    "currency": "VND"
}`,
  },
]

const ADD_COMMON: Row[] = [
  ['service', 'Mã dịch vụ'],
  ['link', 'Link http(s), tối đa 500 ký tự'],
]
const REQUEST_ID: Row = ['request_id', 'Không bắt buộc, nên dùng. Mã đơn bên bạn, tối đa 64 ký tự A-Z a-z 0-9 _ -']
const ADD_TYPES: Record<string, Row[]> = {
  Default: [['quantity', 'Số lượng']],
  'Custom Comments': [['comments', 'Danh sách bình luận cách nhau bằng \\n, số lượng = số dòng']],
}

const ERRORS: Row[] = [
  ['HTTP 200 + error', 'Yêu cầu bị từ chối. Không tạo đơn, không trừ tiền.'],
  ['HTTP 429', 'Quá 60 lần gọi mỗi phút. Chờ sang phút sau rồi gọi lại.'],
  ['HTTP 400', 'Tham số đặt trên URL. Chỉ gửi trong body của POST.'],
  ['HTTP 5xx / timeout', 'Không rõ kết quả. Gửi lại với cùng request_id, hoặc kiểm tra đơn trên web trước.'],
]

function Response({ children }: { children: string }) {
  return (
    <div>
      <h2 className="mb-2 text-sm font-medium text-stone-900">Example response</h2>
      <Code>{children}</Code>
    </div>
  )
}

function SectionView({ section }: { section: Section }) {
  const [type, setType] = useState('Default')
  const isAdd = section.id === 'add'
  const rows: Row[] = [KEY, ['action', `"${section.action}"`], ...(isAdd ? [...ADD_COMMON, ...ADD_TYPES[type], REQUEST_ID] : section.params)]
  return (
    <div className="flex flex-col gap-4" data-testid={`api-${section.id}`}>
      {isAdd ? (
        <Select label="Type" value={type} onChange={setType}>
          {Object.keys(ADD_TYPES).map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </Select>
      ) : null}
      <Table head={['Parameters', 'Description']} rows={rows} />
      <Response>{section.response}</Response>
      {section.note ? <p className="max-w-3xl text-sm text-stone-600">{section.note}</p> : null}
    </div>
  )
}

function ErrorsView() {
  return (
    <div className="flex flex-col gap-4" data-testid="api-errors">
      <Table head={['Response', 'Description']} rows={ERRORS} />
      <Response>{`{
    "error": "Not enough funds on balance"
}`}</Response>
    </div>
  )
}

function InfoRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid gap-x-4 gap-y-1 px-5 py-3 text-sm sm:grid-cols-[minmax(0,2fr)_minmax(0,5fr)]">
      <dt className="text-stone-600">{label}</dt>
      <dd className="min-w-0 break-words font-medium text-stone-900">{children}</dd>
    </div>
  )
}

const MENU = [...SECTIONS.map(({ id, title }) => ({ id, title })), { id: 'errors', title: 'Errors' }]

export function ApiDocsPage() {
  const { session } = useAuth()
  // Mục đang xem nằm trên URL để gửi link thẳng tới từng mục.
  const [params] = useSearchParams()
  const current = MENU.find((m) => m.id === params.get('muc'))?.id ?? 'services'
  const section = SECTIONS.find((s) => s.id === current)
  return (
    <>
      <PageTitle>Tài liệu API</PageTitle>
      <section className="mb-4 rounded-xl border border-stone-200 bg-white">
        <dl className="divide-y divide-stone-100" data-testid="api-info">
          <InfoRow label="API URL">{`${window.location.origin}/api/v2`}</InfoRow>
          <InfoRow label="API Key">
            {session ? (
              <KeyPanel />
            ) : (
              <span>
                <Link to="/dang-nhap" state={{ from: '/api-docs' }} className="text-accent hover:underline">
                  Đăng nhập
                </Link>{' '}
                để lấy key
              </span>
            )}
          </InfoRow>
          <InfoRow label="HTTP Method">POST</InfoRow>
          <InfoRow label="Content-Type">application/x-www-form-urlencoded</InfoRow>
          <InfoRow label="Response">JSON</InfoRow>
        </dl>
      </section>
      <Card>
        <div className="grid gap-6 lg:grid-cols-[13rem_minmax(0,1fr)]">
          <nav aria-label="Mục tài liệu API" className="grid grid-cols-2 content-start gap-1 lg:grid-cols-1">
            {MENU.map((m) => (
              <Link
                key={m.id}
                to={`?muc=${m.id}`}
                replace
                aria-current={m.id === current ? 'true' : undefined}
                className={`rounded-lg px-3 py-2 text-sm font-medium transition-colors duration-150 ease-out ${
                  m.id === current ? 'bg-accent text-white' : 'text-accent hover:bg-accent-soft'
                }`}
              >
                {m.title}
              </Link>
            ))}
          </nav>
          <div className="min-w-0">{section ? <SectionView key={section.id} section={section} /> : <ErrorsView />}</div>
        </div>
      </Card>
    </>
  )
}

function KeyPanel() {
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
    <>
      <ErrorNote error={q.error} />
      {v ? (
        <div className="flex flex-col items-start gap-3 text-sm font-normal" data-testid="api-key-card">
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
    </>
  )
}
