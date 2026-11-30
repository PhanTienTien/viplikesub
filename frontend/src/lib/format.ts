/**
 * Định dạng tiền VNĐ từ chuỗi thập phân của server ("1234567.50" -> "1.234.567,50đ").
 * Thao tác trên chuỗi, không đổi sang number để không mất độ chính xác.
 */
export function formatVnd(value: string | null | undefined, opts: { sign?: boolean } = {}): string {
  if (value === null || value === undefined || value === '') return '—'
  let s = value.trim()
  let negative = false
  if (s.startsWith('-')) {
    negative = true
    s = s.slice(1)
  } else if (s.startsWith('+')) {
    s = s.slice(1)
  }
  const [intRaw, fracRaw = ''] = s.split('.')
  const intPart = (intRaw.replace(/^0+(?=\d)/, '') || '0').replace(/\B(?=(\d{3})+(?!\d))/g, '.')
  const frac = fracRaw.replace(/0+$/, '')
  const body = frac ? `${intPart},${frac.padEnd(2, '0')}` : intPart
  const prefix = negative ? '−' : opts.sign ? '+' : ''
  return `${prefix}${body}đ`
}

/** Chuỗi người dùng gõ ("200.000", "200000") -> chuỗi số nguyên gửi lên server, hoặc null nếu không hợp lệ. */
export function parseWholeVnd(input: string): string | null {
  const digits = input.replace(/[.\s,đ]/g, '')
  return /^\d+$/.test(digits) ? digits.replace(/^0+(?=\d)/, '') : null
}

/** Số tiền admin nhập, cho phép tối đa 2 số lẻ với dấu phẩy: "1.500,5" -> "1500.5". */
export function parseVndAmount(input: string): string | null {
  const s = input.trim().replace(/\s|đ/g, '')
  if (!/^\d{1,3}(\.\d{3})*(,\d{1,2})?$|^\d+(,\d{1,2})?$/.test(s)) return null
  return s.replace(/\./g, '').replace(',', '.')
}

const dateFmt = new Intl.DateTimeFormat('vi-VN', {
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
})

export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—'
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? '—' : dateFmt.format(d)
}
