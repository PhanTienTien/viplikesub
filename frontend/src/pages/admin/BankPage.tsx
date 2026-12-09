import { useRef, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi, meApi, type BankInfo, type BankSettings } from '../../api/endpoints'
import { Button, Card, ConfirmDialog, ErrorNote, Field, PageTitle, TextArea } from '../../components/ui'
import { fieldError } from '../../components/table'
import { formatDate } from '../../lib/format'
import { BlobImage } from '../../components/BlobImage'

const MAX_QR_BYTES = 1024 * 1024
const QR_TYPES = ['image/png', 'image/jpeg', 'image/webp']

export function BankPage() {
  const bank = useQuery({ queryKey: ['admin', 'bank'], queryFn: adminApi.bank })
  return (
    <>
      <PageTitle sub="Khách thấy thông tin này ở trang Ví khi nạp tiền">Tài khoản nhận tiền</PageTitle>
      {bank.data && !bank.data.accountNumber ? (
        <p className="mb-4 max-w-4xl rounded-lg bg-amber-50 px-4 py-3 text-sm text-amber-800" data-testid="bank-missing">
          Chưa lưu số tài khoản nhận tiền: khách {bank.data.qrVersion ? 'chỉ thấy mã QR, không có số tài khoản để sao chép' : 'chưa thấy cách nạp tiền'}. Nhập
          thông tin ngân hàng rồi bấm Lưu.
        </p>
      ) : null}
      <div className="grid max-w-4xl gap-4 lg:grid-cols-2">
        <Card title="Thông tin ngân hàng">
          <ErrorNote error={bank.error} />
          {bank.data ? <BankForm initial={bank.data} /> : null}
        </Card>
        <Card title="Ảnh mã QR">{bank.data ? <QrUpload version={bank.data.qrVersion} /> : null}</Card>
      </div>
    </>
  )
}

function BankForm({ initial }: { initial: BankSettings }) {
  const qc = useQueryClient()
  const [form, setForm] = useState<BankInfo>({
    bankName: initial.bankName,
    accountNumber: initial.accountNumber,
    accountName: initial.accountName,
    notice: initial.notice,
  })
  const [saved, setSaved] = useState(false)

  const save = useMutation({
    mutationFn: () => adminApi.updateBank(form),
    onSuccess: (b) => {
      qc.setQueryData(['admin', 'bank'], b)
      qc.invalidateQueries({ queryKey: ['topup-info'] })
      setSaved(true)
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    setSaved(false)
    save.mutate()
  }

  const set = (k: keyof BankInfo) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value })
  const hasFieldError = ['bankName', 'accountNumber', 'accountName', 'notice'].some((f) => fieldError(save.error, f))
  return (
    <form onSubmit={submit} className="flex flex-col gap-3">
      <Field label="Ngân hàng" value={form.bankName} onChange={set('bankName')} error={fieldError(save.error, 'bankName')} required />
      <Field label="Số tài khoản" value={form.accountNumber} onChange={set('accountNumber')} error={fieldError(save.error, 'accountNumber')} required />
      <Field label="Chủ tài khoản" value={form.accountName} onChange={set('accountName')} error={fieldError(save.error, 'accountName')} required />
      <TextArea
        label="Lưu ý nạp tiền (khách thấy, in đỏ)"
        value={form.notice}
        onChange={(v) => setForm({ ...form, notice: v })}
        error={fieldError(save.error, 'notice')}
      />
      <p className={`-mt-2 text-xs ${form.notice.length > 500 ? 'text-red-700' : 'text-stone-500'}`}>
        VD: Tiền được cộng trong 5–15 phút (8h–22h). Cần hỗ trợ nhắn Zalo 09xx. {form.notice.length}/500
      </p>
      {save.error && !hasFieldError ? <ErrorNote error={save.error} /> : null}
      {saved ? <p className="text-sm text-emerald-700">Đã lưu</p> : null}
      <div>
        <Button type="submit" disabled={save.isPending}>
          Lưu
        </Button>
      </div>
    </form>
  )
}

function QrPreview({ version }: { version: string }) {
  const q = useQuery({ queryKey: ['topup-qr', version], queryFn: () => meApi.topupQr(version), staleTime: Infinity, gcTime: 0 })
  return q.data ? <BlobImage blob={q.data} alt="Mã QR đang dùng" className="size-48 rounded-lg object-contain ring-1 ring-stone-200" data-testid="admin-qr-preview" /> : null
}

function QrUpload({ version }: { version: string | null }) {
  const qc = useQueryClient()
  const input = useRef<HTMLInputElement>(null)
  const [localError, setLocalError] = useState<string>()
  const [confirmDelete, setConfirmDelete] = useState(false)

  const done = (qrVersion: string | null) => {
    qc.setQueryData<BankSettings>(['admin', 'bank'], (b) => (b ? { ...b, qrVersion } : b))
    qc.invalidateQueries({ queryKey: ['topup-info'] })
  }
  const upload = useMutation({ mutationFn: adminApi.uploadQr, onSuccess: (r) => done(r.qrVersion) })
  const remove = useMutation({
    mutationFn: adminApi.deleteQr,
    onSuccess: () => {
      setConfirmDelete(false)
      done(null)
    },
  })

  const pick = (file: File | undefined) => {
    if (input.current) input.current.value = ''
    if (!file) return
    upload.reset()
    if (!QR_TYPES.includes(file.type)) {
      setLocalError('Chỉ nhận ảnh PNG, JPEG hoặc WebP')
      return
    }
    if (file.size > MAX_QR_BYTES) {
      setLocalError('Ảnh tối đa 1 MB')
      return
    }
    setLocalError(undefined)
    upload.mutate(file)
  }

  const error = localError ?? fieldError(upload.error, 'file')
  return (
    <div className="flex flex-col gap-3">
      <p className="text-sm text-stone-600">
        Tải ảnh QR nhận tiền của ngân hàng (lấy trong app ngân hàng). Khách thấy ảnh này cạnh số tài khoản. PNG, JPEG hoặc WebP, tối đa 1 MB.
      </p>
      {version ? (
        <div className="flex flex-col items-start gap-2">
          <QrPreview version={version} />
          <p className="text-xs text-stone-500">Cập nhật {formatDate(version)}</p>
        </div>
      ) : (
        <p className="text-sm text-stone-500" data-testid="admin-qr-empty">
          Chưa có ảnh QR
        </p>
      )}
      <input
        ref={input}
        type="file"
        accept="image/png,image/jpeg,image/webp"
        aria-label="Chọn ảnh QR"
        className="sr-only"
        onChange={(e) => pick(e.target.files?.[0])}
      />
      {error ? <p className="text-sm text-red-700">{error}</p> : null}
      {upload.error && !fieldError(upload.error, 'file') ? <ErrorNote error={upload.error} /> : null}
      {upload.isSuccess && !error ? <p className="text-sm text-emerald-700">Đã lưu ảnh QR</p> : null}
      <div className="flex gap-2">
        <Button type="button" disabled={upload.isPending} onClick={() => input.current?.click()}>
          {upload.isPending ? 'Đang tải…' : version ? 'Thay ảnh QR' : 'Tải ảnh QR'}
        </Button>
        {version ? (
          <Button type="button" variant="danger" onClick={() => setConfirmDelete(true)}>
            Xoá ảnh
          </Button>
        ) : null}
      </div>
      <ConfirmDialog
        open={confirmDelete}
        title="Xoá ảnh QR"
        description="Khách sẽ không còn thấy mã QR, chỉ thấy số tài khoản."
        confirmLabel="Xoá ảnh"
        danger
        pending={remove.isPending}
        error={remove.error}
        onConfirm={() => remove.mutate()}
        onClose={() => setConfirmDelete(false)}
      />
    </div>
  )
}
