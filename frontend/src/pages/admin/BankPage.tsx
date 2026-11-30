import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi, type BankInfo } from '../../api/endpoints'
import { Button, Card, ErrorNote, Field, PageTitle } from '../../components/ui'
import { fieldError } from '../../components/table'

export function BankPage() {
  const bank = useQuery({ queryKey: ['admin', 'bank'], queryFn: adminApi.bank })
  return (
    <>
      <PageTitle sub="Khách thấy thông tin này khi tạo yêu cầu nạp tiền.">Tài khoản nhận tiền</PageTitle>
      <Card className="max-w-lg">
        <ErrorNote error={bank.error} />
        {bank.data ? <BankForm initial={bank.data} /> : null}
      </Card>
    </>
  )
}

function BankForm({ initial }: { initial: BankInfo }) {
  const qc = useQueryClient()
  const [form, setForm] = useState<BankInfo>(initial)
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
  const hasFieldError = ['bankName', 'accountNumber', 'accountName'].some((f) => fieldError(save.error, f))
  return (
    <form onSubmit={submit} className="flex flex-col gap-3">
      <Field label="Ngân hàng" value={form.bankName} onChange={set('bankName')} error={fieldError(save.error, 'bankName')} required />
      <Field label="Số tài khoản" value={form.accountNumber} onChange={set('accountNumber')} error={fieldError(save.error, 'accountNumber')} required />
      <Field label="Chủ tài khoản" value={form.accountName} onChange={set('accountName')} error={fieldError(save.error, 'accountName')} required />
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
