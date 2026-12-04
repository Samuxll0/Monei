import type { ReactNode } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { QuickAddFab } from '../transactions/QuickAddFab';
import { useAuth } from './useAuth';

interface RutaProtegidaProps {
  children?: ReactNode;
}

export function RutaProtegida({ children }: RutaProtegidaProps) {
  const { isAuthenticated, isRestoring } = useAuth();
  const location = useLocation();

  if (isRestoring) {
    return (
      <main className="min-h-dvh bg-slate-50 text-slate-900">
        <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6">
          <div
            role="status"
            className="rounded-2xl border border-slate-200 bg-white p-5 text-center shadow-sm"
          >
            <p className="text-sm font-semibold uppercase tracking-wide text-teal-700">Monei</p>
            <p className="mt-2 text-base font-medium text-slate-800">Verificando tu sesión…</p>
            <p className="mt-1 text-sm text-slate-500">
              Comprobando tus credenciales antes de abrir tus datos.
            </p>
          </div>
        </div>
      </main>
    );
  }

  if (!isAuthenticated) {
    const requestedPath = `${location.pathname}${location.search}${location.hash}`;
    return <Navigate to="/login" replace state={{ from: requestedPath }} />;
  }

  const hideQuickAddFab =
    location.pathname === '/movimientos/nuevo' ||
    /^\/movimientos\/\d+\/editar$/.test(location.pathname);

  return (
    <>
      {children ?? <Outlet />}
      {hideQuickAddFab ? null : <QuickAddFab />}
    </>
  );
}
