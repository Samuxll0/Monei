import type { ReactNode } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { BottomNav } from '../../shared/ui/BottomNav';
import { useOptionalSettings } from '../settings/useSettings';
import { useAuth } from './useAuth';

interface RutaProtegidaProps {
  children?: ReactNode;
}

export function RutaProtegida({ children }: RutaProtegidaProps) {
  const { isAuthenticated, isRestoring } = useAuth();
  const settingsContext = useOptionalSettings();
  const location = useLocation();

  if (isRestoring) {
    return (
      <main className="min-h-dvh bg-monei-bg text-monei-text">
        <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6">
          <div
            role="status"
            className="monei-card p-6 text-center"
          >
            <p className="text-sm font-semibold uppercase tracking-wide text-monei-lime">Monei</p>
            <p className="mt-2 text-base font-medium text-monei-text">Verificando tu sesión…</p>
            <p className="mt-1 text-sm text-monei-muted">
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

  const isTutorialRoute = location.pathname === '/tutorial';
  const isOnboardingRoute = location.pathname === '/onboarding';
  const isTutorialReplay =
    isTutorialRoute && new URLSearchParams(location.search).get('modo') === 'repetir';
  const settings = settingsContext?.settings ?? null;

  if (settings?.tutorialCompleted === false && !isTutorialRoute) {
    const requestedPath = `${location.pathname}${location.search}${location.hash}`;
    return <Navigate to="/tutorial" replace state={{ from: requestedPath }} />;
  }

  if (
    settings &&
    settings.tutorialCompleted !== false &&
    settings.onboardingCompleted === false &&
    !isOnboardingRoute &&
    !isTutorialReplay
  ) {
    const requestedPath = `${location.pathname}${location.search}${location.hash}`;
    return <Navigate to="/onboarding" replace state={{ from: requestedPath }} />;
  }

  const hideQuickAddFab =
    isTutorialRoute ||
    isOnboardingRoute ||
    location.pathname === '/movimientos/nuevo' ||
    /^\/movimientos\/\d+\/editar$/.test(location.pathname);

  return (
    <>
      {children ?? <Outlet />}
      {hideQuickAddFab ? null : <BottomNav />}
    </>
  );
}
