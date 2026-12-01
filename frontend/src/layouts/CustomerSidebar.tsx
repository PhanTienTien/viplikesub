import { useMemo, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { ChevronDown, Plus, Star } from 'lucide-react'
import { meApi, shopApi, type ShopCategory } from '../api/endpoints'
import { PlatformIcon } from '../components/PlatformIcon'
import { useFavorites } from '../lib/favorites'
import { formatVnd } from '../lib/format'

interface PlatformGroup {
  platform: string
  categories: ShopCategory[]
  productCount: number
}

function groupByPlatform(cats: ShopCategory[]): PlatformGroup[] {
  const map = new Map<string, ShopCategory[]>()
  for (const c of cats) map.set(c.platform, [...(map.get(c.platform) ?? []), c])
  return [...map.entries()].map(([platform, categories]) => ({
    platform,
    categories,
    productCount: categories.reduce((s, c) => s + c.products.length, 0),
  }))
}

/**
 * Thanh bên tối của khách (từ lg): số dư + nút nạp, cây "Dịch vụ đang bán" xổ xuống theo nền tảng (có icon thương hiệu).
 * Không lặp các mục của menu đầu trang để mỗi liên kết chỉ có một tên.
 */
export function CustomerSidebar() {
  const services = useQuery({ queryKey: ['shop', 'services'], queryFn: shopApi.services, staleTime: 60_000 })
  const balance = useQuery({ queryKey: ['me', 'balance'], queryFn: meApi.balance })
  const [params] = useSearchParams()
  const location = useLocation()
  const onServices = location.pathname === '/dich-vu'
  const activeProduct = onServices ? params.get('san-pham') : null
  const activePlatformParam = onServices ? params.get('nen-tang') : null
  const favoritesActive = onServices && params.get('yeu-thich') === '1'
  const favorites = useFavorites()
  const groups = useMemo(() => groupByPlatform(services.data ?? []), [services.data])
  // Chỉ đếm gói yêu thích còn đang bán.
  const favoriteCount = useMemo(
    () => (services.data ?? []).reduce((s, c) => s + c.products.reduce((t, p) => t + p.packages.filter((k) => favorites.ids.has(k.id)).length, 0), 0),
    [services.data, favorites.ids],
  )

  // Nền tảng đang mở: theo sản phẩm / nền tảng đang xem, nếu không thì nền tảng đầu tiên.
  const activePlatform =
    activePlatformParam ?? groups.find((g) => g.categories.some((c) => c.products.some((p) => String(p.id) === activeProduct)))?.platform
  const [open, setOpen] = useState<Record<string, boolean>>({})
  const isOpen = (platform: string, index: number) => open[platform] ?? (platform === activePlatform || (!activePlatform && index === 0))

  return (
    <nav className="flex flex-col gap-6" aria-label="Danh mục dịch vụ">
      <div className="rounded-xl border border-side-line bg-side-hover p-4">
        <span className="block text-xs text-side-muted">Số dư</span>
        <span className="money mt-1.5 block text-xl font-medium text-white" data-testid="sidebar-balance">
          {balance.data ? formatVnd(balance.data.balance) : '…'}
        </span>
        <Link
          to="/vi"
          className="mt-3 flex h-8 items-center justify-center gap-1.5 rounded-lg bg-accent text-sm font-medium text-white transition-colors hover:bg-accent-hover"
        >
          <Plus size={16} strokeWidth={1.75} aria-hidden />
          Nạp tiền
        </Link>
      </div>

      <Link
        to="/dich-vu?yeu-thich=1"
        data-testid="sidebar-favorites"
        className={`-mt-2 flex h-10 items-center gap-2.5 rounded-lg px-3 text-sm font-medium transition-colors ${
          favoritesActive ? 'bg-side-active text-white' : 'text-side-text hover:bg-side-hover hover:text-white'
        }`}
      >
        <span aria-hidden className="flex size-[22px] items-center justify-center rounded-md bg-amber-400/15 text-amber-400">
          <Star size={14} strokeWidth={1.75} fill="currentColor" />
        </span>
        Yêu thích
        <span className="ml-auto text-xs font-normal text-side-muted tabular-nums" title="Đã dùng / tối đa theo số dư ví">
          {favorites.loaded ? `${favorites.ids.size}/${favorites.limit}` : favoriteCount}
        </span>
      </Link>

      <div>
        <div className="mb-2 flex items-baseline justify-between px-3">
          <span className="text-xs font-medium text-side-muted">Dịch vụ đang bán</span>
          {activeProduct || activePlatformParam ? (
            <Link to="/dich-vu" className="text-xs text-accent-bright hover:underline">
              Xem tất cả
            </Link>
          ) : null}
        </div>
        {services.data && groups.length === 0 ? <p className="px-3 text-sm text-side-muted">Chưa có dịch vụ nào đang bán</p> : null}
        <ul className="flex flex-col gap-0.5">
          {groups.map((g, i) => {
            const expanded = isOpen(g.platform, i)
            return (
              <li key={g.platform}>
                <button
                  type="button"
                  aria-expanded={expanded}
                  onClick={() => setOpen((o) => ({ ...o, [g.platform]: !expanded }))}
                  className="flex h-10 w-full items-center gap-2.5 rounded-lg px-3 text-left text-sm font-medium text-side-text transition-colors hover:bg-side-hover hover:text-white"
                >
                  <PlatformIcon platform={g.platform} size={22} />
                  <span className="truncate">{g.platform}</span>
                  <span className="ml-auto text-xs font-normal text-side-muted tabular-nums">{g.productCount}</span>
                  <ChevronDown
                    size={16}
                    strokeWidth={1.5}
                    aria-hidden
                    className={`shrink-0 text-side-muted transition-transform duration-150 ${expanded ? '' : '-rotate-90'}`}
                  />
                </button>
                {expanded ? (
                  <ul className="mt-0.5 mb-2 ml-[22px] flex flex-col gap-0.5 border-l border-side-line pl-3">
                    {g.categories.map((c) =>
                      c.products.map((p) => {
                        const active = String(p.id) === activeProduct
                        return (
                          <li key={p.id}>
                            <Link
                              to={`/dich-vu?san-pham=${p.id}`}
                              title={`${c.name} · ${p.name}`}
                              data-testid={`sidebar-product-${p.id}`}
                              className={`flex min-h-8 items-center gap-2 rounded-lg px-2.5 py-1.5 text-sm transition-colors ${
                                active ? 'bg-side-active text-white' : 'text-side-muted hover:bg-side-hover hover:text-white'
                              }`}
                            >
                              <span className="line-clamp-2 min-w-0 flex-1">{p.name}</span>
                              {p.packages.length > 1 ? <span className="shrink-0 text-xs tabular-nums">{p.packages.length} gói</span> : null}
                            </Link>
                          </li>
                        )
                      }),
                    )}
                  </ul>
                ) : null}
              </li>
            )
          })}
        </ul>
      </div>
    </nav>
  )
}
