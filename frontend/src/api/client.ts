const TOKEN_KEY = 'vls.session'

export type Role = 'CUSTOMER' | 'ADMIN'

export interface Session {
  token: string
  userId: number
  username: string
  role: Role
}

export function loadSession(): Session | null {
  try {
    const raw = localStorage.getItem(TOKEN_KEY)
    return raw ? (JSON.parse(raw) as Session) : null
  } catch {
    return null
  }
}

export function saveSession(s: Session | null) {
  if (s) localStorage.setItem(TOKEN_KEY, JSON.stringify(s))
  else localStorage.removeItem(TOKEN_KEY)
}

/** Phát ra khi server trả 401: phiên hết hạn, bị khoá, hoặc đã đổi mật khẩu ở nơi khác. */
export const UNAUTHORIZED_EVENT = 'vls:unauthorized'

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fields: Record<string, string>

  constructor(status: number, code: string, message: string, fields: Record<string, string> = {}) {
    super(message)
    this.status = status
    this.code = code
    this.fields = fields
  }
}

type Query = Record<string, string | number | boolean | undefined | null>

function withQuery(path: string, query?: Query) {
  if (!query) return path
  const qs = new URLSearchParams()
  for (const [k, v] of Object.entries(query)) {
    if (v !== undefined && v !== null && v !== '') qs.set(k, String(v))
  }
  const s = qs.toString()
  return s ? `${path}?${s}` : path
}

export async function api<T>(
  method: 'GET' | 'POST' | 'PUT' | 'DELETE',
  path: string,
  opts: { body?: unknown; query?: Query } = {},
): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  const session = loadSession()
  if (session) headers.Authorization = `Bearer ${session.token}`
  if (opts.body !== undefined) headers['Content-Type'] = 'application/json'

  let res: Response
  try {
    res = await fetch(withQuery(path, opts.query), {
      method,
      headers,
      body: opts.body === undefined ? undefined : JSON.stringify(opts.body),
    })
  } catch {
    throw new ApiError(0, 'network', 'Không kết nối được máy chủ, vui lòng thử lại')
  }

  const text = await res.text()
  const data = text ? safeJson(text) : null

  if (!res.ok) {
    if (res.status === 401 && session) {
      saveSession(null)
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT))
    }
    const d = (data ?? {}) as { error?: string; message?: string; fields?: Record<string, string> }
    throw new ApiError(res.status, d.error ?? 'error', d.message ?? 'Có lỗi xảy ra, vui lòng thử lại', d.fields ?? {})
  }
  return data as T
}

function safeJson(text: string): unknown {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

/** Gửi nội dung file thô (VD ảnh QR) thay vì JSON. Lỗi trả về giống api(). */
export async function apiUpload<T>(method: 'PUT' | 'POST', path: string, file: Blob): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json', 'Content-Type': file.type || 'application/octet-stream' }
  const session = loadSession()
  if (session) headers.Authorization = `Bearer ${session.token}`
  let res: Response
  try {
    res = await fetch(path, { method, headers, body: file })
  } catch {
    throw new ApiError(0, 'network', 'Không kết nối được máy chủ, vui lòng thử lại')
  }
  const text = await res.text()
  const data = text ? safeJson(text) : null
  if (!res.ok) {
    const d = (data ?? {}) as { error?: string; message?: string; fields?: Record<string, string> }
    throw new ApiError(res.status, d.error ?? 'error', d.message ?? 'Có lỗi xảy ra, vui lòng thử lại', d.fields ?? {})
  }
  return data as T
}

/** Tải file nhị phân cần đăng nhập (VD ảnh QR) thành object URL để gán cho <img>. Không có (404) → null. */
export async function apiObjectUrl(path: string): Promise<string | null> {
  const headers: Record<string, string> = {}
  const session = loadSession()
  if (session) headers.Authorization = `Bearer ${session.token}`
  const res = await fetch(path, { headers })
  if (res.status === 404) return null
  if (!res.ok) throw new ApiError(res.status, 'error', 'Không tải được ảnh')
  return URL.createObjectURL(await res.blob())
}
