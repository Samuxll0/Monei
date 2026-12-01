import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { BrowserRouter, Route, Routes } from 'react-router-dom';
import { CheckEmailPage } from './features/auth/CheckEmailPage';
import { RegisterPage } from './features/auth/RegisterPage';
import { VerifyEmailPage } from './features/auth/VerifyEmailPage';
import { HealthStatusPage } from './features/health/HealthStatusPage';

const queryClient = new QueryClient();

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <Routes>
          <Route path="/" element={<HealthStatusPage />} />
          <Route path="/registro" element={<RegisterPage />} />
          <Route path="/revisa-tu-correo" element={<CheckEmailPage />} />
          <Route path="/verificar" element={<VerifyEmailPage />} />
        </Routes>
      </BrowserRouter>
    </QueryClientProvider>
  );
}

export default App;
