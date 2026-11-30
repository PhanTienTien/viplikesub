import { ApiError } from '../api/client'

export const th = 'px-3 py-2 text-left text-xs font-medium text-stone-500'
export const td = 'px-3 py-2.5 text-sm align-middle'
export const tdNum = 'px-3 py-2.5 text-sm text-right tabular-nums align-middle whitespace-nowrap'

/** Lỗi theo trường từ phản hồi 400 của server. */
export function fieldError(error: unknown, field: string): string | undefined {
  return error instanceof ApiError ? error.fields[field] : undefined
}
