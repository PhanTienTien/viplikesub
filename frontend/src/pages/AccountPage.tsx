import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { authApi, meApi, type Profile } from '../api/endpoints'
import { useAuth } from '../auth/useAuth'
import { Button, Card, ErrorNote, Field, PageTitle } from '../components/ui'
import { fieldError } from '../components/table'
import { formatDate } from '../lib/format'
import { tierLabel } from '../lib/labels'

export function AccountPage() {
  return (
    <>
      <PageTitle>Tài khoản</PageTitle>
      <div className="grid gap-4 md:grid-cols-2">
        <ProfileCard />
        <PasswordCard />
      </div>
    </>
  )
}

function ProfileCard() {
  const profile = useQuery({ queryKey: ['me', 'profile'], queryFn: meApi.profile })
  return (
    <Card title="Hồ sơ">
      <ErrorNote error={profile.error} />
      {profile.data ? <ProfileForm p={profile.data} /> : null}
    </Card>
  )
}

function ProfileForm({ p }: { p: Profile }) {
  const qc = useQueryClient()
  const [email, setEmail] = useState(p.email)
  const [saved, setSaved] = useState(false)

  const update = useMutation({
    mutationFn: () => meApi.updateProfile(email),
    onSuccess: (p) => {
      qc.setQueryData(['me', 'profile'], p)
      setSaved(true)
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    setSaved(false)
    update.mutate()
  }

  return (
        <form onSubmit={submit} className="flex flex-col gap-3">
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
            <dt className="text-stone-500">Tên đăng nhập</dt>
            <dd className="font-medium">{p.username}</dd>
            <dt className="text-stone-500">Cấp</dt>
            <dd>{tierLabel[p.tier]}</dd>
            <dt className="text-stone-500">Ngày tạo</dt>
            <dd className="tabular-nums">{formatDate(p.createdAt)}</dd>
          </dl>
          <Field label="Email" type="email" value={email} onChange={(e) => setEmail(e.target.value)} error={fieldError(update.error, 'email')} required />
          {saved ? <p className="text-sm text-emerald-700">Đã lưu</p> : null}
          <div>
            <Button type="submit" disabled={update.isPending || email === p.email}>
              Lưu
            </Button>
          </div>
        </form>
  )
}

function PasswordCard() {
  const { signIn } = useAuth()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [mismatch, setMismatch] = useState(false)
  const [done, setDone] = useState(false)

  const change = useMutation({
    mutationFn: () => authApi.changePassword(current, next),
    onSuccess: (s) => {
      signIn(s)
      setCurrent('')
      setNext('')
      setConfirm('')
      setDone(true)
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    setDone(false)
    if (next !== confirm) {
      setMismatch(true)
      return
    }
    setMismatch(false)
    change.mutate()
  }

  return (
    <Card title="Đổi mật khẩu">
      <form onSubmit={submit} className="flex flex-col gap-3">
        <Field
          label="Mật khẩu hiện tại"
          type="password"
          autoComplete="current-password"
          value={current}
          onChange={(e) => setCurrent(e.target.value)}
          error={fieldError(change.error, 'currentPassword')}
          required
        />
        <Field
          label="Mật khẩu mới"
          type="password"
          autoComplete="new-password"
          hint="Tối thiểu 8 ký tự"
          value={next}
          onChange={(e) => setNext(e.target.value)}
          error={fieldError(change.error, 'newPassword')}
          required
        />
        <Field
          label="Nhập lại mật khẩu mới"
          type="password"
          autoComplete="new-password"
          value={confirm}
          onChange={(e) => setConfirm(e.target.value)}
          error={mismatch ? 'Mật khẩu nhập lại không khớp' : undefined}
          required
        />
        {done ? <p className="text-sm text-emerald-700">Đã đổi mật khẩu. Các phiên đăng nhập khác đã bị đăng xuất.</p> : null}
        <div>
          <Button type="submit" disabled={change.isPending}>
            Đổi mật khẩu
          </Button>
        </div>
      </form>
    </Card>
  )
}
