import { Link, useLocation } from 'react-router-dom';

function isRouteActive(pathname: string, target: string): boolean {
  if (target === '/') {
    return pathname === '/';
  }
  return pathname === target || pathname.startsWith(`${target}/`);
}

export function BottomNav() {
  const { pathname } = useLocation();

  const homeActive = isRouteActive(pathname, '/');
  const transactionsActive = isRouteActive(pathname, '/movimientos');
  const accountsActive = isRouteActive(pathname, '/cuentas');
  const profileActive = isRouteActive(pathname, '/perfil');

  return (
    <nav
      aria-label="Navegación principal"
      className="fixed inset-x-0 bottom-0 z-30 border-t border-monei-border bg-monei-surface/95 backdrop-blur-md"
    >
      <div className="mx-auto grid w-full max-w-md grid-cols-5 items-end px-2 pt-1.5 pb-[max(0.5rem,env(safe-area-inset-bottom))] sm:max-w-lg md:max-w-2xl">
        <Link
          to="/"
          aria-current={homeActive ? 'page' : undefined}
          className={`flex min-h-11 flex-col items-center justify-center gap-0.5 rounded-2xl px-1 py-1 text-[11px] font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
            homeActive ? 'text-monei-lime' : 'text-monei-muted hover:text-monei-text'
          }`}
        >
          <svg
            aria-hidden="true"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
            strokeLinejoin="round"
            className="h-5 w-5"
          >
            <path d="M3 10.5 12 3l9 7.5" />
            <path d="M5 9.5V20a1 1 0 0 0 1 1h4v-6h4v6h4a1 1 0 0 0 1-1V9.5" />
          </svg>
          <span>Inicio</span>
        </Link>

        <Link
          to="/movimientos"
          aria-current={transactionsActive ? 'page' : undefined}
          className={`flex min-h-11 flex-col items-center justify-center gap-0.5 rounded-2xl px-1 py-1 text-[11px] font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
            transactionsActive ? 'text-monei-lime' : 'text-monei-muted hover:text-monei-text'
          }`}
        >
          <svg
            aria-hidden="true"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
            strokeLinejoin="round"
            className="h-5 w-5"
          >
            <path d="m17 2 4 4-4 4" />
            <path d="M3 11v-1a4 4 0 0 1 4-4h14" />
            <path d="m7 22-4-4 4-4" />
            <path d="M21 13v1a4 4 0 0 1-4 4H3" />
          </svg>
          <span>Movimientos</span>
        </Link>

        <div className="flex justify-center">
          <Link
            to="/movimientos/nuevo"
            aria-label="Registrar movimiento"
            title="Registrar movimiento"
            className="-mt-6 inline-flex h-14 w-14 items-center justify-center rounded-[18px] bg-monei-lime text-monei-on-lime shadow-[var(--monei-shadow-lime)] ring-4 ring-monei-bg transition hover:bg-monei-lime-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
          >
            <svg
              aria-hidden="true"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth={2.5}
              strokeLinecap="round"
              strokeLinejoin="round"
              className="h-7 w-7"
            >
              <path d="M12 5v14" />
              <path d="M5 12h14" />
            </svg>
          </Link>
        </div>

        <Link
          to="/cuentas"
          aria-current={accountsActive ? 'page' : undefined}
          className={`flex min-h-11 flex-col items-center justify-center gap-0.5 rounded-2xl px-1 py-1 text-[11px] font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
            accountsActive ? 'text-monei-lime' : 'text-monei-muted hover:text-monei-text'
          }`}
        >
          <svg
            aria-hidden="true"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
            strokeLinejoin="round"
            className="h-5 w-5"
          >
            <rect width="20" height="14" x="2" y="5" rx="2" />
            <path d="M2 10h20" />
          </svg>
          <span>Cuentas</span>
        </Link>

        <Link
          to="/perfil"
          aria-current={profileActive ? 'page' : undefined}
          className={`flex min-h-11 flex-col items-center justify-center gap-0.5 rounded-2xl px-1 py-1 text-[11px] font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
            profileActive ? 'text-monei-lime' : 'text-monei-muted hover:text-monei-text'
          }`}
        >
          <svg
            aria-hidden="true"
            viewBox="0 0 24 24"
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
            strokeLinejoin="round"
            className="h-5 w-5"
          >
            <circle cx="12" cy="8" r="4" />
            <path d="M4 20a8 8 0 0 1 16 0" />
          </svg>
          <span>Perfil</span>
        </Link>
      </div>
    </nav>
  );
}
