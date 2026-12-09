import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { AdminLayout, AuthLayout, CustomerLayout, DocsLayout, RequireAuth } from './layouts/Layouts'
import { LoginPage, RegisterPage } from './pages/AuthPages'
import { WalletPage } from './pages/WalletPage'
import { CashflowPage } from './pages/CashflowPage'
import { ServicesPage } from './pages/ServicesPage'
import { OrdersPage } from './pages/OrdersPage'
import { SupportPage } from './pages/SupportPage'
import { ApiDocsPage } from './pages/ApiDocsPage'
import { SupportRequestsPage } from './pages/admin/SupportRequestsPage'
import { AdminOrdersPage } from './pages/admin/AdminOrdersPage'
import { RefillsPage } from './pages/admin/RefillsPage'
import { DashboardPage } from './pages/admin/DashboardPage'
import { SettingsPage } from './pages/admin/SettingsPage'
import { AccountPage } from './pages/AccountPage'
import { UsersPage } from './pages/admin/UsersPage'
import { TopupsPage } from './pages/admin/TopupsPage'
import { BankPage } from './pages/admin/BankPage'
import { PackagesPage } from './pages/admin/PackagesPage'
import { CategoriesPage } from './pages/admin/CategoriesPage'
import { PartnerServicesPage } from './pages/admin/PartnerServicesPage'
import { PartnerPage } from './pages/admin/PartnerPage'
import { AlertsPage } from './pages/admin/AlertsPage'
import { LoginHistoryPage } from './pages/admin/LoginHistoryPage'

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<AuthLayout />}>
          <Route path="/dang-nhap" element={<LoginPage />} />
          <Route path="/dang-ky" element={<RegisterPage />} />
        </Route>

        <Route element={<DocsLayout />}>
          <Route path="/api-docs" element={<ApiDocsPage />} />
        </Route>

        <Route element={<RequireAuth />}>
          <Route element={<CustomerLayout />}>
            <Route path="/dich-vu" element={<ServicesPage />} />
            <Route path="/don-hang" element={<OrdersPage />} />
            <Route path="/ho-tro" element={<SupportPage />} />
            <Route path="/vi" element={<WalletPage />} />
            <Route path="/dong-tien" element={<CashflowPage />} />
            <Route path="/tai-khoan" element={<AccountPage />} />
          </Route>
        </Route>

        <Route element={<RequireAuth admin />}>
          <Route path="/admin" element={<AdminLayout />}>
            <Route index element={<Navigate to="/admin/tong-quan" replace />} />
            <Route path="tong-quan" element={<DashboardPage />} />
            <Route path="cai-dat" element={<SettingsPage />} />
            <Route path="nguoi-dung" element={<UsersPage />} />
            <Route path="nap-tien" element={<TopupsPage />} />
            <Route path="ngan-hang" element={<BankPage />} />
            <Route path="don-hang" element={<AdminOrdersPage />} />
            <Route path="ho-tro" element={<SupportRequestsPage />} />
            <Route path="bao-hanh" element={<RefillsPage />} />
            <Route path="san-pham" element={<PackagesPage />} />
            <Route path="danh-muc" element={<CategoriesPage />} />
            <Route path="dich-vu-doi-tac" element={<PartnerServicesPage />} />
            <Route path="doi-tac" element={<PartnerPage />} />
            <Route path="canh-bao" element={<AlertsPage />} />
            <Route path="lich-su-dang-nhap" element={<LoginHistoryPage />} />
          </Route>
        </Route>

        <Route path="*" element={<Navigate to="/dich-vu" replace />} />
      </Routes>
    </BrowserRouter>
  )
}
