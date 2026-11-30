import { useEffect, type ReactNode } from 'react'
import { NavLink, Navigate, Outlet, useLocation } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { adminOrderApi, siteApi, type SiteInfo } from '../api/endpoints'
import { useAuth } from '../auth/useAuth'

function navClass({ isActive }: { isActive: boolean }) {
  return [
    'shrink-0 whitespace-nowrap rounded-md px-3 py-2 text-sm font-medium',
    isActive ? 'bg-accent-soft text-accent' : 'text-stone-600 hover:bg-stone-100 hover:text-stone-900',
  ].join(' ')
}

/** Tên website + liên hệ (công khai). Đặt tiêu đề tab theo tên website. */
function useSite(): SiteInfo | undefined {
  const q = useQuery({ queryKey: ['site'], queryFn: siteApi.info, staleTime: 5 * 60_000 })
  const name = q.data?.name
  useEffect(() => {
    if (name) document.title = name
  }, [name])
  return q.data
}

function UserMenu() {
  const { session, signOut } = useAuth()
  if (!session) return null
  return (
    <div className="flex items-center gap-3 text-sm">
      <span className="hidden text-stone-600 sm:inline">{session.username}</span>
      <button onClick={signOut} className="rounded-md px-2 py-1 text-stone-600 hover:bg-stone-100 hover:text-stone-900">
        Đăng xuất
      </button>
    </div>
  )
}

export function RequireAuth({ admin }: { admin?: boolean }) {
  const { session } = useAuth()
  const location = useLocation()
  if (!session) return <Navigate to="/dang-nhap" replace state={{ from: location.pathname }} />
  if (admin && session.role !== 'ADMIN') return <Navigate to="/dich-vu" replace />
  return <Outlet />
}

function Footer({ site }: { site?: SiteInfo }) {
  if (!site) return null
  const items: ReactNode[] = []
  if (site.phone) items.push(<span key="p">Điện thoại: <a className="hover:underline" href={`tel:${site.phone.replace(/[^0-9+]/g, '')}`}>{site.phone}</a></span>)
  if (site.zalo) items.push(<span key="z">Zalo: {site.zalo}</span>)
  if (site.email) items.push(<span key="e">Email: <a className="hover:underline" href={`mailto:${site.email}`}>{site.email}</a></span>)
  if (site.supportUrl) items.push(<a key="u" className="hover:underline" href={site.supportUrl} target="_blank" rel="noreferrer noopener">Kênh hỗ trợ</a>)
  return (
    <footer className="border-t border-stone-200 bg-white" data-testid="site-footer">
      <div className="mx-auto flex max-w-5xl flex-wrap items-center gap-x-5 gap-y-1 px-4 py-4 text-sm text-stone-600">
        <span className="font-medium text-stone-800">{site.name}</span>
        {items}
      </div>
    </footer>
  )
}

export function CustomerLayout() {
  const { session } = useAuth()
  const site = useSite()
  const links = (
    <>
      <NavLink to="/dich-vu" className={navClass}>
        Dịch vụ
      </NavLink>
      <NavLink to="/don-hang" className={navClass}>
        Đơn hàng
      </NavLink>
      <NavLink to="/vi" className={navClass}>
        Ví
      </NavLink>
      <NavLink to="/tai-khoan" className={navClass}>
        Tài khoản
      </NavLink>
      {session?.role === 'ADMIN' ? (
        <NavLink to="/admin" className={navClass}>
          Quản trị
        </NavLink>
      ) : null}
    </>
  )
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="border-b border-stone-200 bg-white">
        <div className="mx-auto flex h-14 max-w-5xl items-center justify-between gap-4 px-4">
          <div className="flex min-w-0 items-center gap-4">
            <span className="truncate font-semibold text-stone-900" data-testid="site-name">
              {site?.name ?? ''}
            </span>
            <nav className="hidden gap-1 sm:flex" aria-label="Chính">
              {links}
            </nav>
          </div>
          <UserMenu />
        </div>
        {/* Mobile: thanh menu cuộn ngang dưới đầu trang */}
        <nav className="flex gap-1 overflow-x-auto border-t border-stone-100 px-2 py-1 sm:hidden" aria-label="Chính (di động)">
          {links}
        </nav>
      </header>
      <main className="mx-auto w-full max-w-5xl flex-1 px-4 py-6">
        <Outlet />
      </main>
      <Footer site={site} />
    </div>
  )
}

function Group({ title, children }: { title: string; children: ReactNode }) {
  return (
    <>
      <span className="mt-3 hidden px-3 text-xs font-medium text-stone-400 first:mt-0 md:block">{title}</span>
      {children}
    </>
  )
}

export function AdminLayout() {
  const location = useLocation()
  const site = useSite()
  const reviewing = location.pathname === '/admin/don-hang' && location.search.includes('NEEDS_REVIEW')
  const review = useQuery({ queryKey: ['admin', 'needs-review-count'], queryFn: adminOrderApi.needsReviewCount, refetchInterval: 30_000 })
  return (
    <div className="min-h-dvh">
      <header className="border-b border-stone-200 bg-white">
        <div className="mx-auto flex h-14 max-w-7xl items-center justify-between gap-4 px-4">
          <div className="flex min-w-0 items-center gap-4">
            <span className="truncate font-semibold text-stone-900">{site?.name ?? ''} · Quản trị</span>
            <NavLink to="/dich-vu" className="hidden text-sm text-stone-600 hover:text-stone-900 sm:inline">
              Về trang khách
            </NavLink>
          </div>
          <UserMenu />
        </div>
      </header>
      <div className="mx-auto flex max-w-7xl flex-col gap-6 px-4 py-6 md:flex-row">
        <nav className="-mx-4 flex shrink-0 gap-1 overflow-x-auto px-4 md:mx-0 md:w-52 md:flex-col md:overflow-visible md:px-0" aria-label="Quản trị">
          <Group title="Vận hành">
            <NavLink to="/admin/tong-quan" className={navClass}>
              Tổng quan
            </NavLink>
            <NavLink to="/admin/don-hang" end className={({ isActive }) => navClass({ isActive: isActive && !reviewing })}>
              Đơn hàng
            </NavLink>
            <NavLink to="/admin/don-hang?status=NEEDS_REVIEW" className={() => navClass({ isActive: reviewing })}>
              Đơn cần kiểm tra
              {review.data && review.data.count > 0 ? (
                <span className="ml-2 rounded-full bg-amber-100 px-2 py-0.5 text-xs text-amber-800 tabular-nums" data-testid="review-count">
                  {review.data.count}
                </span>
              ) : null}
            </NavLink>
            <NavLink to="/admin/bao-hanh" className={navClass}>
              Bảo hành
            </NavLink>
            <NavLink to="/admin/nap-tien" className={navClass}>
              Nạp tiền
            </NavLink>
            <NavLink to="/admin/nguoi-dung" className={navClass}>
              Người dùng
            </NavLink>
          </Group>
          <Group title="Danh mục bán">
            <NavLink to="/admin/san-pham" className={navClass}>
              Sản phẩm &amp; gói
            </NavLink>
            <NavLink to="/admin/danh-muc" className={navClass}>
              Danh mục
            </NavLink>
            <NavLink to="/admin/dich-vu-doi-tac" className={navClass}>
              Dịch vụ smm17
            </NavLink>
            <NavLink to="/admin/doi-tac" className={navClass}>
              Đối tác
            </NavLink>
          </Group>
          <Group title="Hệ thống">
            <NavLink to="/admin/canh-bao" className={navClass}>
              Cảnh báo
            </NavLink>
            <NavLink to="/admin/cai-dat" className={navClass}>
              Cài đặt
            </NavLink>
            <NavLink to="/admin/ngan-hang" className={navClass}>
              Ngân hàng
            </NavLink>
          </Group>
        </nav>
        <main className="min-w-0 flex-1">
          <Outlet />
        </main>
      </div>
    </div>
  )
}

export function AuthLayout() {
  const { session } = useAuth()
  const site = useSite()
  if (session) return <Navigate to={session.role === 'ADMIN' ? '/admin' : '/dich-vu'} replace />
  return (
    <div className="flex min-h-dvh flex-col">
      <div className="flex flex-1 items-start justify-center px-4 pt-16 sm:pt-24">
        <div className="w-full max-w-sm">
          <p className="mb-6 text-center text-lg font-semibold text-stone-900">{site?.name ?? ''}</p>
          <Outlet />
        </div>
      </div>
      <Footer site={site} />
    </div>
  )
}
