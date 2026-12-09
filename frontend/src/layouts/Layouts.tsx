import { useEffect, type ComponentType, type ReactNode } from 'react'
import { NavLink, Navigate, Outlet, useLocation } from 'react-router'
import { useQuery } from '@tanstack/react-query'
import {
  AlertTriangle,
  Bell,
  Boxes,
  ClipboardList,
  FolderTree,
  Gauge,
  History,
  Landmark,
  LayoutList,
  LifeBuoy,
  Plug,
  ReceiptText,
  Settings,
  ShieldCheck,
  Users,
  Wallet,
} from 'lucide-react'
import { adminOrderApi, siteApi, type SiteInfo } from '../api/endpoints'
import { useAuth } from '../auth/useAuth'
import { CustomerSidebar } from './CustomerSidebar'

const navBase = 'shrink-0 whitespace-nowrap rounded-lg text-sm font-medium transition-colors duration-150 ease-out'

/** Menu ngang của khách (đầu trang). */
function navClass({ isActive }: { isActive: boolean }) {
  return `${navBase} px-3 py-2 ${isActive ? 'bg-accent-soft text-accent' : 'text-stone-600 hover:bg-stone-100 hover:text-stone-900'}`
}

/** Hàng menu trên thanh bên tối: cao 36px, icon 16px, mục đang chọn có vạch nhấn bên trái. */
function sideClass(isActive: boolean) {
  return `${navBase} relative flex h-9 items-center gap-2.5 px-3 ${
    isActive
      ? 'bg-side-active text-white before:absolute before:inset-y-2 before:left-0 before:w-0.5 before:rounded-full before:bg-accent-bright'
      : 'text-side-text hover:bg-side-hover hover:text-white'
  }`
}

/** Menu admin cuộn ngang trên màn nhỏ (nền sáng). */
function mobileAdminClass(isActive: boolean) {
  return `${navBase} flex h-9 items-center gap-2 px-3 ${isActive ? 'bg-accent-soft text-accent' : 'text-stone-600 hover:bg-stone-100'}`
}

function SideIcon({ icon: Icon }: { icon: ComponentType<{ size?: number; strokeWidth?: number; 'aria-hidden'?: boolean }> }) {
  return <Icon size={16} strokeWidth={1.5} aria-hidden />
}

/** Dấu hiệu website: ô vuông màu nhấn với chữ cái đầu của tên. */
function Brand({ site, dark, testId }: { site?: SiteInfo; dark?: boolean; testId?: string }) {
  const name = site?.name ?? ''
  return (
    <span className="flex min-w-0 items-center gap-2.5">
      <span aria-hidden className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-accent text-sm font-semibold text-white">
        {name.slice(0, 1).toUpperCase()}
      </span>
      <span className={`truncate text-base font-semibold ${dark ? 'text-white' : 'text-stone-900'}`} data-testid={testId}>
        {name}
      </span>
    </span>
  )
}

/**
 * Khung chung: thanh bên tối cao hết màn hình (từ lg), cột phải gồm đầu trang + nội dung trải hết bề rộng.
 * Nội dung vào trang có hiệu ứng nhẹ (đổi theo đường dẫn).
 */
function Shell({ site, sidebar, header, footer = true }: { site?: SiteInfo; sidebar: ReactNode; header: ReactNode; footer?: boolean }) {
  const location = useLocation()
  return (
    <div className="flex min-h-dvh">
      <aside className="side-scroll sticky top-0 hidden h-dvh w-72 shrink-0 flex-col overflow-y-auto bg-side lg:flex">
        <div className="flex h-16 shrink-0 items-center border-b border-side-line px-5">
          <Brand site={site} dark testId="site-name" />
        </div>
        <div className="flex-1 px-3 py-5">{sidebar}</div>
      </aside>
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 border-b border-stone-200 bg-white/90 backdrop-blur">{header}</header>
        <main key={location.pathname} className="page-enter w-full flex-1 px-4 py-6 md:px-8 md:py-8">
          <Outlet />
        </main>
        {footer ? <Footer site={site} /> : null}
      </div>
    </div>
  )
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
      <button onClick={signOut} className="rounded-lg px-2 py-1 text-stone-600 transition-colors hover:bg-stone-100 hover:text-stone-900">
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
      <div className="flex flex-wrap items-center gap-x-5 gap-y-1 px-4 py-4 text-sm text-stone-600 md:px-8">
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
      <NavLink to="/dong-tien" className={navClass}>
        Dòng tiền
      </NavLink>
      <NavLink to="/ho-tro" className={navClass}>
        Hỗ trợ
      </NavLink>
      <NavLink to="/api-docs" className={navClass}>
        API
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
  const header = (
    <>
      <div className="flex h-16 items-center justify-between gap-4 px-4 md:px-8">
        <div className="flex min-w-0 items-center gap-6">
          <span className="lg:hidden">
            <Brand site={site} />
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
    </>
  )
  return <Shell site={site} sidebar={<CustomerSidebar />} header={header} />
}

/** Tài liệu API xem được khi chưa đăng nhập. */
export function DocsLayout() {
  const { session } = useAuth()
  return session ? <CustomerLayout /> : <PublicLayout />
}

function PublicLayout() {
  const site = useSite()
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="border-b border-stone-200 bg-white">
        <div className="flex h-16 items-center justify-between gap-4 px-4 md:px-8">
          <Brand site={site} />
          <nav className="flex gap-1" aria-label="Tài khoản">
            <NavLink to="/dang-nhap" state={{ from: '/api-docs' }} className={navClass}>
              Đăng nhập
            </NavLink>
            <NavLink to="/dang-ky" className={navClass}>
              Đăng ký
            </NavLink>
          </nav>
        </div>
      </header>
      <main className="w-full min-w-0 flex-1 px-4 py-6 md:px-8 md:py-8">
        <Outlet />
      </main>
      <Footer site={site} />
    </div>
  )
}

interface AdminItem {
  to: string
  label: string
  icon: ComponentType<{ size?: number; strokeWidth?: number; 'aria-hidden'?: boolean }>
  end?: boolean
  review?: boolean
}

const ADMIN_GROUPS: { title: string; items: AdminItem[] }[] = [
  {
    title: 'Vận hành',
    items: [
      { to: '/admin/tong-quan', label: 'Tổng quan', icon: Gauge },
      { to: '/admin/don-hang', label: 'Đơn hàng', icon: ClipboardList, end: true },
      { to: '/admin/don-hang?status=NEEDS_REVIEW', label: 'Đơn cần kiểm tra', icon: AlertTriangle, review: true },
      { to: '/admin/ho-tro', label: 'Hỗ trợ', icon: LifeBuoy },
      { to: '/admin/bao-hanh', label: 'Bảo hành', icon: ShieldCheck },
      { to: '/admin/nap-tien', label: 'Nạp tiền', icon: Wallet },
      { to: '/admin/nguoi-dung', label: 'Người dùng', icon: Users },
    ],
  },
  {
    title: 'Danh mục bán',
    items: [
      { to: '/admin/san-pham', label: 'Sản phẩm & gói', icon: Boxes },
      { to: '/admin/danh-muc', label: 'Danh mục', icon: FolderTree },
      { to: '/admin/dich-vu-doi-tac', label: 'Dịch vụ smm17', icon: LayoutList },
      { to: '/admin/doi-tac', label: 'Đối tác', icon: Plug },
    ],
  },
  {
    title: 'Hệ thống',
    items: [
      { to: '/admin/canh-bao', label: 'Cảnh báo', icon: Bell },
      { to: '/admin/lich-su-dang-nhap', label: 'Lịch sử đăng nhập', icon: History },
      { to: '/admin/cai-dat', label: 'Cài đặt', icon: Settings },
      { to: '/admin/ngan-hang', label: 'Ngân hàng', icon: Landmark },
    ],
  },
]

export function AdminLayout() {
  const location = useLocation()
  const site = useSite()
  const reviewing = location.pathname === '/admin/don-hang' && location.search.includes('NEEDS_REVIEW')
  const review = useQuery({ queryKey: ['admin', 'needs-review-count'], queryFn: adminOrderApi.needsReviewCount, refetchInterval: 30_000 })
  const reviewCount = review.data?.count ?? 0

  // "Đơn hàng" và "Đơn cần kiểm tra" cùng đường dẫn, phân biệt bằng tham số status.
  const active = (item: AdminItem, isActive: boolean) => (item.review ? reviewing : item.end ? isActive && !reviewing : isActive)

  const items = (cls: (active: boolean) => string, withCount: boolean) =>
    ADMIN_GROUPS.flatMap((g) => g.items).map((item) => (
      <NavLink key={item.to} to={item.to} end={item.end} className={({ isActive }) => cls(active(item, isActive))}>
        <SideIcon icon={item.icon} />
        {item.label}
        {withCount && item.review && reviewCount > 0 ? (
          <span className="money ml-auto rounded-md bg-amber-400/15 px-1.5 text-xs text-amber-300" data-testid="review-count">
            {reviewCount}
          </span>
        ) : null}
      </NavLink>
    ))

  const sidebar = (
    <nav className="flex flex-col gap-0.5" aria-label="Quản trị">
      {ADMIN_GROUPS.map((g) => (
        <div key={g.title} className="mt-6 flex flex-col gap-0.5 first:mt-0">
          {/* Nhãn nhóm gần các mục của nó (8) hơn nhóm phía trên (24). */}
          <span className="mb-2 px-3 text-xs font-medium text-side-muted">{g.title}</span>
          {items(sideClass, true).filter((el) => g.items.some((i) => i.to === el.key))}
        </div>
      ))}
    </nav>
  )

  const header = (
    <>
      <div className="flex h-16 items-center justify-between gap-4 px-4 md:px-8">
        <div className="flex min-w-0 items-center gap-4">
          <span className="lg:hidden">
            <Brand site={site} />
          </span>
          <span className="rounded-md bg-stone-100 px-2 py-1 text-xs font-medium text-stone-600">Quản trị</span>
          <NavLink to="/dich-vu" className="hidden text-sm text-stone-500 transition-colors hover:text-stone-900 sm:inline">
            Về trang khách
          </NavLink>
        </div>
        <UserMenu />
      </div>
      <nav className="flex gap-1 overflow-x-auto border-t border-stone-100 px-2 py-1 lg:hidden" aria-label="Quản trị (di động)">
        {items(mobileAdminClass, false)}
      </nav>
    </>
  )
  return <Shell site={site} sidebar={sidebar} header={header} footer={false} />
}

/** Những gì sản phẩm làm thật (không có số liệu bịa): giá theo lượt, ví, theo dõi + hoàn tiền tự động. */
const FACTS = [
  { icon: ReceiptText, text: 'Giá tính theo từng lượt, xem trước tổng tiền trước khi đặt' },
  { icon: Wallet, text: 'Nạp tiền vào ví bằng chuyển khoản, mỗi lần có mã riêng' },
  { icon: ClipboardList, text: 'Theo dõi từng đơn, đơn chạy thiếu được hoàn tiền vào ví' },
]

export function AuthLayout() {
  const { session } = useAuth()
  const site = useSite()
  if (session) return <Navigate to={session.role === 'ADMIN' ? '/admin' : '/dich-vu'} replace />
  return (
    <div className="flex min-h-dvh flex-col">
      <div className="mx-auto grid w-full max-w-5xl flex-1 items-center gap-10 px-4 py-12 md:grid-cols-[1fr_minmax(0,24rem)] md:gap-16 md:px-6">
        <div>
          <p className="text-base font-semibold text-stone-900">{site?.name ?? ''}</p>
          <h1 className="mt-6 max-w-md text-[32px] font-medium leading-[1.15] text-stone-900 md:text-[40px]">
            Tăng like, follow, view cho tài khoản mạng xã hội
          </h1>
          <ul className="mt-8 hidden flex-col gap-4 md:flex">
            {FACTS.map((f) => (
              <li key={f.text} className="flex items-start gap-3 text-sm text-stone-600">
                <span className="mt-0.5 text-stone-500">
                  <SideIcon icon={f.icon} />
                </span>
                {f.text}
              </li>
            ))}
          </ul>
        </div>
        <div className="w-full">
          <Outlet />
        </div>
      </div>
      <Footer site={site} />
    </div>
  )
}
