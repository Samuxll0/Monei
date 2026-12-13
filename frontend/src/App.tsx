import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { AuthProvider } from './features/auth/AuthContext';
import { CheckEmailPage } from './features/auth/CheckEmailPage';
import { ForgotPasswordPage } from './features/auth/ForgotPasswordPage';
import { LoginPage } from './features/auth/LoginPage';
import { RegisterPage } from './features/auth/RegisterPage';
import { ResetPasswordPage } from './features/auth/ResetPasswordPage';
import { RutaProtegida } from './features/auth/RutaProtegida';
import { VerifyEmailPage } from './features/auth/VerifyEmailPage';
import { AccountsPage } from './features/accounts/AccountsPage';
import { CategoriesPage } from './features/categories/CategoriesPage';
import { OnboardingWizardPage } from './features/onboarding/OnboardingWizardPage';
import { TutorialPage } from './features/onboarding/TutorialPage';
import { ProfilePage } from './features/profile/ProfilePage';
import { SettingsProvider } from './features/settings/SettingsContext';
import { SettingsPage } from './features/settings/SettingsPage';
import { HomeSummaryPage } from './features/stats/HomeSummaryPage';
import { NewTransactionPage } from './features/transactions/NewTransactionPage';
import { TransactionDetailPage } from './features/transactions/TransactionDetailPage';
import { TransactionsPage } from './features/transactions/TransactionsPage';
import { WhatsAppLinkPage } from './features/whatsapp/WhatsAppLinkPage';

const queryClient = new QueryClient();

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <SettingsProvider>
          <BrowserRouter>
            <Routes>
              <Route element={<RutaProtegida />}>
                <Route path="/" element={<HomeSummaryPage />} />
                <Route path="/cuentas" element={<AccountsPage />} />
                <Route path="/categorias" element={<CategoriesPage />} />
                <Route path="/movimientos" element={<TransactionsPage />} />
                <Route path="/movimientos/nuevo" element={<NewTransactionPage />} />
                <Route path="/movimientos/:id" element={<TransactionDetailPage />} />
                <Route path="/movimientos/:id/editar" element={<NewTransactionPage />} />
                <Route path="/perfil" element={<ProfilePage />} />
                <Route path="/configuracion" element={<SettingsPage />} />
                <Route path="/configuracion/whatsapp" element={<WhatsAppLinkPage />} />
                <Route path="/tutorial" element={<TutorialPage />} />
                <Route path="/onboarding" element={<OnboardingWizardPage />} />
              </Route>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/registro" element={<RegisterPage />} />
              <Route path="/revisa-tu-correo" element={<CheckEmailPage />} />
              <Route path="/verificar" element={<VerifyEmailPage />} />
              <Route path="/recuperar" element={<ForgotPasswordPage />} />
              <Route path="/restablecer" element={<ResetPasswordPage />} />
            </Routes>
          </BrowserRouter>
        </SettingsProvider>
      </AuthProvider>
    </QueryClientProvider>
  );
}

export default App;
