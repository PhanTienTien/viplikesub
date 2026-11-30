import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { AdminLayout, AuthLayout, CustomerLayout, RequireAuth } from './layouts/Layouts'
import { LoginPage, RegisterPage } from './pages/AuthPages'
import { WalletPage } from './pages/WalletPage'
import { AccountPage } from './pages/AccountPage'
import { UsersPage } from './pages/admin/UsersPage'
import { TopupsPage } from './pages/admin/TopupsPage'
import { BankPage } from './pages/admin/BankPage'
import { PackagesPage } from './pages/admin/PackagesPage'
import { CategoriesPage } from './pages/admin/CategoriesPage'
import { PartnerServicesPage } from './pages/admin/PartnerServicesPage'
import { PartnerPage } from './pages/admin/PartnerPage'
import { AlertsPage } from './pages/admin/AlertsPage'

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route element={<AuthLayout />}>
          <Route path="/dang-nhap" element={<LoginPage />} />
          <Route path="/dang-ky" element={<RegisterPage />} />
        </Route>

        <Route element={<RequireAuth />}>
          <Route element={<CustomerLayout />}>
            <Route path="/vi" element={<WalletPage />} />
            <Route path="/tai-khoan" element={<AccountPage />} />
          </Route>
        </Route>

        <Route element={<RequireAuth admin />}>
          <Route path="/admin" element={<AdminLayout />}>
            <Route index element={<Navigate to="/admin/nap-tien" replace />} />
            <Route path="nguoi-dung" element={<UsersPage />} />
            <Route path="nap-tien" element={<TopupsPage />} />
            <Route path="ngan-hang" element={<BankPage />} />
            <Route path="san-pham" element={<PackagesPage />} />
            <Route path="danh-muc" element={<CategoriesPage />} />
            <Route path="dich-vu-doi-tac" element={<PartnerServicesPage />} />
            <Route path="doi-tac" element={<PartnerPage />} />
            <Route path="canh-bao" element={<AlertsPage />} />
          </Route>
        </Route>

        <Route path="*" element={<Navigate to="/vi" replace />} />
      </Routes>
    </BrowserRouter>
  )
}
