import { useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { useMutation } from '@tanstack/react-query'
import { authApi } from '../api/endpoints'
import { useAuth } from '../auth/useAuth'
import { Button, ErrorNote, Field } from '../components/ui'
import { fieldError } from '../components/table'

export function LoginPage() {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [identifier, setIdentifier] = useState('')
  const [password, setPassword] = useState('')

  const login = useMutation({
    mutationFn: () => authApi.login(identifier, password),
    onSuccess: (s) => {
      signIn(s)
      const from = (location.state as { from?: string } | null)?.from
      navigate(from ?? (s.role === 'ADMIN' ? '/admin' : '/dich-vu'), { replace: true })
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    login.mutate()
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-4 rounded-xl border border-stone-200 bg-white p-6 md:p-8">
      <h1 className="text-xl font-medium">Đăng nhập</h1>
      <Field label="Tên đăng nhập hoặc email" autoComplete="username" value={identifier} onChange={(e) => setIdentifier(e.target.value)} required />
      <Field label="Mật khẩu" type="password" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required />
      <ErrorNote error={login.error} />
      <Button type="submit" disabled={login.isPending}>
        {login.isPending ? 'Đang đăng nhập…' : 'Đăng nhập'}
      </Button>
      <p className="text-center text-sm text-stone-600">
        Chưa có tài khoản?{' '}
        <Link to="/dang-ky" className="font-medium text-accent hover:underline">
          Đăng ký
        </Link>
      </p>
    </form>
  )
}

export function RegisterPage() {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const [username, setUsername] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [mismatch, setMismatch] = useState(false)

  const register = useMutation({
    mutationFn: () => authApi.register(username, email, password),
    onSuccess: (s) => {
      signIn(s)
      navigate('/dich-vu', { replace: true })
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    if (password !== confirm) {
      setMismatch(true)
      return
    }
    setMismatch(false)
    register.mutate()
  }

  const err = register.error
  return (
    <form onSubmit={submit} className="flex flex-col gap-4 rounded-xl border border-stone-200 bg-white p-6 md:p-8">
      <h1 className="text-xl font-medium">Tạo tài khoản</h1>
      <Field
        label="Tên đăng nhập"
        autoComplete="username"
        hint="3–30 ký tự: chữ không dấu, số, dấu _"
        value={username}
        onChange={(e) => setUsername(e.target.value)}
        error={fieldError(err, 'username')}
        required
      />
      <Field label="Email" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} error={fieldError(err, 'email')} required />
      <Field
        label="Mật khẩu"
        type="password"
        autoComplete="new-password"
        hint="Tối thiểu 8 ký tự"
        value={password}
        onChange={(e) => setPassword(e.target.value)}
        error={fieldError(err, 'password')}
        required
      />
      <Field
        label="Nhập lại mật khẩu"
        type="password"
        autoComplete="new-password"
        value={confirm}
        onChange={(e) => setConfirm(e.target.value)}
        error={mismatch ? 'Mật khẩu nhập lại không khớp' : undefined}
        required
      />
      {err && Object.keys((err as { fields?: object }).fields ?? {}).length === 0 ? <ErrorNote error={err} /> : null}
      <Button type="submit" disabled={register.isPending}>
        {register.isPending ? 'Đang tạo…' : 'Đăng ký'}
      </Button>
      <p className="text-center text-sm text-stone-600">
        Đã có tài khoản?{' '}
        <Link to="/dang-nhap" className="font-medium text-accent hover:underline">
          Đăng nhập
        </Link>
      </p>
    </form>
  )
}
