import { useEffect, useId, useRef, useState, type ButtonHTMLAttributes, type InputHTMLAttributes, type ReactNode } from 'react'
import type { Tone } from '../lib/labels'
import { ApiError } from '../api/client'

function cx(...parts: (string | false | null | undefined)[]) {
  return parts.filter(Boolean).join(' ')
}

/* Hiệu ứng: chỉ đổi màu nền / viền và nhấn nhẹ, một đường cong, 150ms. Không transition-all, không phóng to khi rê chuột. */
const motion = 'transition-[color,background-color,border-color,transform] duration-150 ease-out active:scale-[0.98]'

type Variant = 'primary' | 'secondary' | 'danger' | 'ghost'

const variants: Record<Variant, string> = {
  primary: 'bg-accent text-white hover:bg-accent-hover disabled:bg-stone-300 disabled:active:scale-100',
  secondary: 'bg-white text-stone-900 border border-stone-200 hover:bg-stone-100 disabled:text-stone-400 disabled:active:scale-100',
  danger: 'bg-white text-red-700 border border-red-200 hover:bg-red-50 disabled:text-stone-400 disabled:active:scale-100',
  ghost: 'text-stone-600 hover:bg-stone-100 hover:text-stone-900 disabled:text-stone-400',
}

export function Button({
  variant = 'primary',
  size = 'md',
  className,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant; size?: 'sm' | 'md' }) {
  return (
    <button
      {...rest}
      className={cx(
        'inline-flex items-center justify-center gap-2 rounded-lg font-medium disabled:cursor-not-allowed',
        motion,
        size === 'sm' ? 'h-8 px-3 text-sm' : 'h-10 px-4 text-sm',
        variants[variant],
        className,
      )}
    />
  )
}

const control = 'rounded-lg border bg-white text-sm text-stone-900 placeholder:text-stone-400 transition-[border-color] duration-150 ease-out'

export function Field({
  label,
  error,
  hint,
  className,
  ...input
}: InputHTMLAttributes<HTMLInputElement> & { label: string; error?: string; hint?: string }) {
  const id = useId()
  return (
    <div className={cx('flex flex-col gap-1.5', className)}>
      <label htmlFor={id} className="text-sm font-medium text-stone-700">
        {label}
      </label>
      <input
        id={id}
        {...input}
        aria-invalid={error ? true : undefined}
        className={cx('h-10 px-3', control, error ? 'border-red-400' : 'border-stone-200 hover:border-stone-300 focus:border-accent')}
      />
      {error ? <p className="text-sm text-red-700">{error}</p> : hint ? <p className="text-sm text-stone-500">{hint}</p> : null}
    </div>
  )
}

export function TextArea({ label, value, onChange, error }: { label: string; value: string; onChange: (v: string) => void; error?: string }) {
  const id = useId()
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium text-stone-700">
        {label}
      </label>
      <textarea
        id={id}
        rows={3}
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className={cx('px-3 py-2', control, error ? 'border-red-400' : 'border-stone-200 hover:border-stone-300 focus:border-accent')}
      />
      {error ? <p className="text-sm text-red-700">{error}</p> : null}
    </div>
  )
}

const dotTone: Record<Tone, string> = {
  neutral: 'bg-stone-400',
  success: 'bg-emerald-600',
  warning: 'bg-amber-500',
  danger: 'bg-red-600',
  info: 'bg-sky-600',
}

/** Trạng thái = chấm màu + chữ (không chỉ dùng màu). */
export function Status({ tone, children }: { tone: Tone; children: ReactNode }) {
  return (
    <span className="inline-flex items-center gap-2 whitespace-nowrap text-sm text-stone-800">
      <span aria-hidden className={cx('size-2 shrink-0 rounded-full', dotTone[tone])} />
      {children}
    </span>
  )
}

export function Card({ title, actions, children, className }: { title?: string; actions?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={cx('rounded-xl border border-stone-200 bg-white', className)}>
      {title ? (
        <header className="flex items-center justify-between gap-3 border-b border-stone-200 px-5 py-4">
          <h2 className="text-base font-medium text-stone-900">{title}</h2>
          {actions}
        </header>
      ) : null}
      <div className="p-5">{children}</div>
    </section>
  )
}

export function PageTitle({ children, sub }: { children: ReactNode; sub?: ReactNode }) {
  return (
    <div className="mb-6">
      <h1 className="text-[28px] font-medium leading-tight text-stone-900">{children}</h1>
      {sub ? <p className="mt-2 max-w-2xl text-sm text-stone-500">{sub}</p> : null}
    </div>
  )
}

/** Số tiền kiểu biên lai: mono, chữ số đều. Chi tiết riêng của sản phẩm — chỉ dùng cho tiền. */
export function Money({ children, className, testId }: { children: ReactNode; className?: string; testId?: string }) {
  return (
    <span className={cx('money', className)} data-testid={testId}>
      {children}
    </span>
  )
}

/** Khối biên lai: các dòng nhãn / giá trị, đường kẻ chấm, dòng tổng. */
export function Receipt({
  lines,
  totalLabel,
  total,
  totalTestId,
  className,
}: {
  lines: { label: string; value: ReactNode }[]
  totalLabel: string
  total: ReactNode
  totalTestId?: string
  className?: string
}) {
  return (
    <div className={cx('rounded-lg bg-stone-100 px-4 py-3 text-sm', className)}>
      {lines.map((l) => (
        <div key={l.label} className="flex items-baseline justify-between gap-4 py-0.5 text-stone-600">
          <span>{l.label}</span>
          <span className="money text-stone-800">{l.value}</span>
        </div>
      ))}
      <div className="receipt-rule my-2" />
      <div className="flex items-baseline justify-between gap-4">
        <span className="font-medium">{totalLabel}</span>
        <span className="money text-base font-medium text-stone-900" data-testid={totalTestId}>
          {total}
        </span>
      </div>
    </div>
  )
}

export function ErrorNote({ error }: { error: unknown }) {
  if (!error) return null
  const message = error instanceof ApiError ? error.message : 'Có lỗi xảy ra, vui lòng thử lại'
  return (
    <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-800">
      {message}
    </p>
  )
}

export function Pagination({ page, size, total, onPage }: { page: number; size: number; total: number; onPage: (p: number) => void }) {
  const pages = Math.max(1, Math.ceil(total / size))
  return (
    <div className="flex items-center justify-between gap-3 pt-4 text-sm text-stone-500">
      <span className="tabular-nums">
        Trang {page + 1}/{pages} · {total} dòng
      </span>
      <div className="flex gap-2">
        <Button size="sm" variant="secondary" disabled={page <= 0} onClick={() => onPage(page - 1)}>
          Trước
        </Button>
        <Button size="sm" variant="secondary" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>
          Sau
        </Button>
      </div>
    </div>
  )
}

export function Empty({ children }: { children: ReactNode }) {
  return <p className="py-10 text-center text-sm text-stone-500">{children}</p>
}

const dialogClass = 'm-auto rounded-2xl border border-stone-200 bg-white p-0 shadow-[0_8px_24px_rgba(0,0,0,0.06)] backdrop:bg-stone-900/40'

/** Hộp thoại chung (form sửa...). */
export function Modal({
  open,
  title,
  children,
  onClose,
  wide,
}: {
  open: boolean
  title: string
  children: ReactNode
  onClose: () => void
  wide?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) d.showModal()
    else if (!open && d.open) d.close()
  }, [open])
  return (
    <dialog ref={ref} onClose={onClose} className={cx(dialogClass, wide ? 'w-[min(44rem,calc(100vw-2rem))]' : 'w-[min(28rem,calc(100vw-2rem))]')}>
      <div className="flex max-h-[85vh] flex-col gap-4 overflow-y-auto p-6">
        <h2 className="text-lg font-medium">{title}</h2>
        {open ? children : null}
      </div>
    </dialog>
  )
}

export function Select({
  label,
  value,
  onChange,
  children,
  className,
}: {
  label: string
  value: string
  onChange: (v: string) => void
  children: ReactNode
  className?: string
}) {
  const id = useId()
  return (
    <div className={cx('flex flex-col gap-1.5', className)}>
      <label htmlFor={id} className="text-sm font-medium text-stone-700">
        {label}
      </label>
      <select id={id} value={value} onChange={(e) => onChange(e.target.value)} className={cx('h-10 px-3', control, 'border-stone-200 hover:border-stone-300 focus:border-accent')}>
        {children}
      </select>
    </div>
  )
}

export function Checkbox({ label, checked, onChange, disabled }: { label: string; checked: boolean; onChange: (v: boolean) => void; disabled?: boolean }) {
  return (
    <label className={cx('inline-flex items-center gap-2 text-sm', disabled && 'text-stone-400')}>
      <input type="checkbox" checked={checked} disabled={disabled} onChange={(e) => onChange(e.target.checked)} className="size-4 accent-accent" />
      {label}
    </label>
  )
}

/** Hộp thoại xác nhận. Khi requireReason, nút xác nhận chỉ bật khi đã nhập lý do. */
export function ConfirmDialog({
  open,
  title,
  description,
  confirmLabel,
  danger,
  requireReason,
  reasonLabel = 'Lý do',
  children,
  pending,
  error,
  onConfirm,
  onClose,
}: {
  open: boolean
  title: string
  description?: ReactNode
  confirmLabel: string
  danger?: boolean
  requireReason?: boolean
  reasonLabel?: string
  children?: ReactNode
  pending?: boolean
  error?: unknown
  onConfirm: (reason: string) => void
  onClose: () => void
}) {
  const ref = useRef<HTMLDialogElement>(null)
  const [reason, setReason] = useState('')

  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) {
      setReason('')
      d.showModal()
    } else if (!open && d.open) {
      d.close()
    }
  }, [open])

  return (
    <dialog ref={ref} onClose={onClose} className={cx(dialogClass, 'w-[min(28rem,calc(100vw-2rem))]')}>
      <form
        method="dialog"
        className="flex flex-col gap-4 p-6"
        onSubmit={(e) => {
          e.preventDefault()
          onConfirm(reason.trim())
        }}
      >
        <h2 className="text-lg font-medium">{title}</h2>
        {description ? <div className="text-sm text-stone-600">{description}</div> : null}
        {children}
        <TextArea label={requireReason ? reasonLabel : `${reasonLabel} (không bắt buộc)`} value={reason} onChange={setReason} />
        <ErrorNote error={error} />
        <div className="flex justify-end gap-2 pt-1">
          <Button type="button" variant="secondary" onClick={onClose}>
            Huỷ
          </Button>
          <Button type="submit" variant={danger ? 'danger' : 'primary'} disabled={pending || (requireReason && !reason.trim())}>
            {pending ? 'Đang xử lý…' : confirmLabel}
          </Button>
        </div>
      </form>
    </dialog>
  )
}
