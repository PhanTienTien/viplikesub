import { useMemo } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { meApi, type FavoritesView } from '../api/endpoints'

const KEY = ['me', 'favorites'] as const

/**
 * Gói yêu thích của khách (lưu trên máy chủ). Bấm sao đổi ngay trên giao diện; lưu lỗi thì trả về trạng thái cũ.
 */
export function useFavorites() {
  const qc = useQueryClient()
  const q = useQuery({ queryKey: KEY, queryFn: meApi.favorites })
  const ids = useMemo(() => new Set(q.data?.packageIds ?? []), [q.data])

  const toggle = useMutation({
    mutationFn: ({ id, on }: { id: number; on: boolean }) => (on ? meApi.addFavorite(id) : meApi.removeFavorite(id)),
    onMutate: async ({ id, on }) => {
      await qc.cancelQueries({ queryKey: KEY })
      const prev = qc.getQueryData<FavoritesView>(KEY)
      if (prev) {
        const cur = prev.packageIds
        qc.setQueryData<FavoritesView>(KEY, { ...prev, packageIds: on ? [...cur.filter((x) => x !== id), id] : cur.filter((x) => x !== id) })
      }
      return { prev }
    },
    onError: (_e, _v, ctx) => {
      if (ctx?.prev) qc.setQueryData(KEY, ctx.prev)
    },
    onSettled: () => qc.invalidateQueries({ queryKey: KEY }),
  })

  return {
    ids,
    loaded: q.isSuccess,
    /** Số gói được phép theo số dư ví hiện tại (đã gồm gói miễn phí). */
    limit: q.data?.limit ?? 0,
    amountPerSlot: q.data?.amountPerSlot ?? '0',
    toggle: (id: number) => toggle.mutate({ id, on: !ids.has(id) }),
    error: toggle.error,
    clearError: toggle.reset,
  }
}
