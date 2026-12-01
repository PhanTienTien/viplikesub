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

function splitDecimal(value: string): { neg: boolean; int: string; frac: string } {
  let s = value.trim()
  const neg = s.startsWith('-')
  if (neg || s.startsWith('+')) s = s.slice(1)
  const [int = '0', frac = ''] = s.split('.')
  return { neg, int: int.replace(/^0+(?=\d)/, '') || '0', frac }
}

/**
 * Giá THEO ĐƠN VỊ: tối thiểu 2, tối đa 4 số lẻ, dấu phẩy thập phân. "0.05" -> "0,05đ", "0.0525" -> "0,0525đ".
 * Nhiều dịch vụ có giá < 1đ / lượt nên không bao giờ làm tròn về số nguyên.
 */
export function formatUnitPrice(value: string | null | undefined): string {
  if (!value || !/^[-+]?\d+(\.\d+)?$/.test(value.trim())) return '—'
  const { neg, int, frac } = splitDecimal(value)
  const trimmed = frac.replace(/0+$/, '')
  const shown = trimmed.length < 2 ? trimmed.padEnd(2, '0') : trimmed.slice(0, 4)
  const intPart = int.replace(/\B(?=(\d{3})+(?!\d))/g, '.')
  return `${neg ? '−' : ''}${intPart},${shown}đ`
}

/** Giá cho 1000 đơn vị, tính bằng dịch dấu thập phân (không dùng số thực): "0.05" -> "50". */
export function per1000(value: string | null | undefined): string | null {
  if (!value || !/^[-+]?\d+(\.\d+)?$/.test(value.trim())) return null
  const { neg, int, frac } = splitDecimal(value)
  const padded = frac.padEnd(3, '0')
  const newInt = (int + padded.slice(0, 3)).replace(/^0+(?=\d)/, '') || '0'
  const rest = padded.slice(3)
  return `${neg ? '-' : ''}${newInt}${rest ? `.${rest}` : ''}`
}

/**
 * Giá admin gõ theo 1000 lượt ("1.300", "50", "52,5") -> giá MỖI LƯỢT gửi server ("1.3", "0.05", "0.0525").
 * Dịch dấu thập phân trên chuỗi; tối đa 1 số lẻ để giá mỗi lượt không quá 4 số lẻ. Không hợp lệ / ≤ 0 -> null.
 */
export function unitFromPer1000(input: string): string | null {
  const v = parseVndAmount(input)
  if (v === null) return null
  const [int, frac = ''] = v.split('.')
  if (frac.length > 1) return null
  const digits = (int + frac).replace(/^0+/, '')
  if (!digits) return null
  const shift = 3 + frac.length
  const padded = digits.padStart(shift + 1, '0')
  const whole = padded.slice(0, padded.length - shift).replace(/^0+(?=\d)/, '')
  const dec = padded.slice(padded.length - shift).replace(/0+$/, '')
  return dec ? `${whole}.${dec}` : whole
}

/** "0,05đ · ≈ 50đ / 1000" */
export function formatUnitWithThousand(value: string | null | undefined): string {
  const k = per1000(value)
  return k === null ? '—' : `${formatUnitPrice(value)} · ≈ ${formatVnd(k)} / 1000`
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
