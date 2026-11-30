import { NavLink, Navigate, Outlet, useLocation } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import { adminOrderApi } from '../api/endpoints'
import { useAuth } from '../auth/useAuth'

function navClass({ isActive }: { isActive: boolean }) {
  return [
    'rounded-md px-3 py-2 text-sm font-medium',
    isActive ? 'bg-accent-soft text-accent' : 'text-stone-600 hover:bg-stone-100 hover:text-stone-900',
  ].join(' ')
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

export function CustomerLayout() {
  const { session } = useAuth()
  return (
    <div className="min-h-dvh">
      <header className="border-b border-stone-200 bg-white">
        <div className="mx-auto flex h-14 max-w-5xl items-center justify-between gap-4 px-4">
          <div className="flex items-center gap-1 sm:gap-4">
            <span className="mr-2 font-semibold text-stone-900">viplikesub</span>
            <nav className="flex gap-1">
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
            </nav>
          </div>
          <UserMenu />
        </div>
      </header>
      <main className="mx-auto max-w-5xl px-4 py-6">
        <Outlet />
      </main>
    </div>
  )
}

export function AdminLayout() {
  const location = useLocation()
  const reviewing = location.pathname === '/admin/don-hang' && location.search.includes('NEEDS_REVIEW')
  const review = useQuery({ queryKey: ['admin', 'needs-review-count'], queryFn: adminOrderApi.needsReviewCount, refetchInterval: 30_000 })
  return (
    <div className="min-h-dvh">
      <header className="border-b border-stone-200 bg-white">
        <div className="mx-auto flex h-14 max-w-7xl items-center justify-between gap-4 px-4">
          <div className="flex items-center gap-4">
            <span className="font-semibold text-stone-900">viplikesub · Quản trị</span>
            <NavLink to="/vi" className="text-sm text-stone-600 hover:text-stone-900">
              Về trang khách
            </NavLink>
          </div>
          <UserMenu />
        </div>
      </header>
      <div className="mx-auto flex max-w-7xl flex-col gap-6 px-4 py-6 md:flex-row">
        <nav className="flex shrink-0 flex-wrap gap-1 md:w-48 md:flex-col md:flex-nowrap" aria-label="Quản trị">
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
          <NavLink to="/admin/nguoi-dung" className={navClass}>
            Người dùng
          </NavLink>
          <NavLink to="/admin/nap-tien" className={navClass}>
            Nạp tiền
          </NavLink>
          <NavLink to="/admin/ngan-hang" className={navClass}>
            Ngân hàng
          </NavLink>
          <span className="mt-3 hidden px-3 text-xs font-medium text-stone-400 md:block">Danh mục bán</span>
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
          <NavLink to="/admin/canh-bao" className={navClass}>
            Cảnh báo
          </NavLink>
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
  if (session) return <Navigate to={session.role === 'ADMIN' ? '/admin' : '/dich-vu'} replace />
  return (
    <div className="flex min-h-dvh items-start justify-center px-4 pt-16 sm:pt-24">
      <div className="w-full max-w-sm">
        <p className="mb-6 text-center text-lg font-semibold text-stone-900">viplikesub</p>
        <Outlet />
      </div>
    </div>
  )
}
