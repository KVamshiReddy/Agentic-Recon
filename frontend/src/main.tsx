import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Route, Routes } from 'react-router'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Toaster } from 'sonner'
import { ApiError } from './api/client'
import { Layout } from './components/Layout'
import { SessionProvider } from './state/session'
import { AuthProvider } from './state/auth'
import { AuthGate } from './components/AuthGate'
import { DashboardPage } from './pages/Dashboard'
import { HomePage } from './pages/Home'
import { TourPage } from './pages/Tour'
import { PositionsPage } from './pages/Positions'
import { BreaksPage } from './pages/Breaks'
import { RunsPage } from './pages/Runs'
import { RunDetailPage } from './pages/RunDetail'
import { SettlementPage } from './pages/Settlement'
import { TradesPage } from './pages/Trades'
import { ProfilePage } from './pages/Profile'
import { AccountPage } from './pages/Account'
import { CompaniesPage } from './pages/Companies'
import { LoginPage } from './pages/Login'
import { JoinPage } from './pages/Join'
import { ForgotPage } from './pages/Forgot'
import { ConnectionsPage } from './pages/Connections'
import { NotFoundPage } from './pages/NotFound'
import './index.css'

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 10_000,
      refetchOnWindowFocus: true,
      // Retry only when the backend could not be reached; a 4xx will not fix itself.
      retry: (failures, error) => error instanceof ApiError && error.status === 0 && failures < 2,
    },
  },
})

function ThemedToaster() {
  return (
    <Toaster
      position="bottom-right"
      theme="light"
      closeButton
      toastOptions={{
        style: {
          background: 'var(--surface)',
          color: 'var(--ink)',
          border: '1px solid var(--axis)',
          borderLeft: '3px solid var(--accent)',
          borderRadius: 'var(--radius-md)',
          boxShadow: '0 8px 24px -12px rgba(28, 25, 23, 0.3)',
          fontFamily: 'var(--font-sans)',
        },
      }}
    />
  )
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <AuthProvider>
          <SessionProvider>
            <Routes>
              <Route path="login" element={<LoginPage />} />
              <Route path="join" element={<JoinPage />} />
              <Route path="forgot" element={<ForgotPage />} />
              <Route index element={<HomePage />} />
              <Route element={<AuthGate><Layout /></AuthGate>}>
                <Route path="dashboard" element={<DashboardPage />} />
                <Route path="tour" element={<TourPage />} />
                <Route path="positions" element={<PositionsPage />} />
                <Route path="breaks" element={<BreaksPage />} />
                <Route path="runs" element={<RunsPage />} />
                <Route path="runs/:runId" element={<RunDetailPage />} />
                <Route path="settlement" element={<SettlementPage />} />
                <Route path="trades" element={<TradesPage />} />
                <Route path="profile" element={<ProfilePage />} />
                <Route path="account" element={<AccountPage />} />
                <Route path="connections" element={<ConnectionsPage />} />
                <Route path="companies" element={<CompaniesPage />} />
                <Route path="*" element={<NotFoundPage />} />
              </Route>
            </Routes>
            <ThemedToaster />
          </SessionProvider>
        </AuthProvider>
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
)
