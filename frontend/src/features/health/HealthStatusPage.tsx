import { Link } from 'react-router-dom';
import { ProfileMenu } from '../auth/ProfileMenu';
import { useOptionalAuth } from '../auth/useAuth';
import { useHealthQuery } from './useHealthQuery';

export function HealthStatusPage() {
  const auth = useOptionalAuth();
  const { data, isLoading, isError, isFetching, refetch } = useHealthQuery();

  const isConnected = data?.status === 'UP';
  const isEmptyOrInvalid = !isLoading && !isError && !isConnected;

  const userInitial = auth?.user?.name.trim().charAt(0).toUpperCase() || 'M';

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-between gap-6 px-4 pt-6 pb-28 sm:max-w-lg sm:pt-10">
        <header className="flex items-start justify-between gap-3">
          <div className="space-y-1">
            <p className="text-xs font-semibold uppercase tracking-[0.18em] text-monei-lime">
              Monei
            </p>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">
              Estado del servicio
            </h1>
            <p className="text-sm text-monei-muted">
              Verificación inicial entre la aplicación web y la API.
            </p>
          </div>
          <ProfileMenu />
        </header>

        <div className="space-y-6">
          {auth?.user ? (
            <div className="space-y-5">
              <div className="monei-card-forest p-5">
                <div className="flex items-center gap-3.5">
                  <span
                    aria-hidden="true"
                    className="flex h-12 w-12 shrink-0 items-center justify-center rounded-full bg-monei-bg/40 text-lg font-bold text-monei-lime ring-2 ring-monei-lime/60"
                  >
                    {userInitial}
                  </span>
                  <div className="min-w-0 space-y-0.5">
                    <p className="text-xs font-medium uppercase tracking-wider text-monei-lime/90">
                      Cuenta activa
                    </p>
                    <p className="truncate text-sm text-monei-text/95">
                      Sesión activa:{' '}
                      <strong className="font-semibold text-monei-text">{auth.user.name}</strong> (
                      {auth.user.email})
                    </p>
                  </div>
                </div>
              </div>

              <div className="grid grid-cols-4 gap-2.5">
                <Link
                  to="/cuentas"
                  className="group flex min-h-11 flex-col items-center gap-2 rounded-2xl p-1 text-center focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                >
                  <span className="flex h-14 w-14 items-center justify-center rounded-[18px] border border-monei-border bg-monei-surface text-monei-text transition group-hover:border-monei-border-strong group-hover:bg-monei-elevated">
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="1.9"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="h-5 w-5"
                    >
                      <rect x="2.5" y="5" width="19" height="14" rx="3" />
                      <path d="M2.5 10h19" />
                      <path d="M7 15h3" />
                    </svg>
                  </span>
                  <span className="text-[11px] font-medium leading-tight text-monei-text">
                    Mis cuentas
                  </span>
                </Link>

                <Link
                  to="/categorias"
                  className="group flex min-h-11 flex-col items-center gap-2 rounded-2xl p-1 text-center focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                >
                  <span className="flex h-14 w-14 items-center justify-center rounded-[18px] border border-monei-border bg-monei-surface text-monei-text transition group-hover:border-monei-border-strong group-hover:bg-monei-elevated">
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="1.9"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="h-5 w-5"
                    >
                      <rect x="3" y="3" width="7.5" height="7.5" rx="2" />
                      <rect x="13.5" y="3" width="7.5" height="7.5" rx="2" />
                      <rect x="3" y="13.5" width="7.5" height="7.5" rx="2" />
                      <rect x="13.5" y="13.5" width="7.5" height="7.5" rx="2" />
                    </svg>
                  </span>
                  <span className="text-[11px] font-medium leading-tight text-monei-text">
                    Categorías
                  </span>
                </Link>

                <Link
                  to="/movimientos"
                  className="group flex min-h-11 flex-col items-center gap-2 rounded-2xl p-1 text-center focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                >
                  <span className="flex h-14 w-14 items-center justify-center rounded-[18px] border border-monei-border bg-monei-surface text-monei-text transition group-hover:border-monei-border-strong group-hover:bg-monei-elevated">
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="1.9"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="h-5 w-5"
                    >
                      <path d="M7 7h11l-3-3" />
                      <path d="M17 17H6l3 3" />
                      <path d="M6 10V7" />
                      <path d="M18 14v3" />
                    </svg>
                  </span>
                  <span className="text-[11px] font-medium leading-tight text-monei-text">
                    Movimientos
                  </span>
                </Link>

                <Link
                  to="/movimientos/nuevo"
                  className="group flex min-h-11 flex-col items-center gap-2 rounded-2xl p-1 text-center focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                >
                  <span className="flex h-14 w-14 items-center justify-center rounded-[18px] border border-transparent bg-monei-lime text-[#0B0D0C] shadow-[var(--monei-shadow-lime)] transition group-hover:bg-monei-lime-hover">
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth="2.2"
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="h-5 w-5"
                    >
                      <path d="M12 5v14" />
                      <path d="M5 12h14" />
                    </svg>
                  </span>
                  <span className="text-[11px] font-medium leading-tight text-monei-text">
                    + Nuevo movimiento
                  </span>
                </Link>
              </div>
            </div>
          ) : null}

          <section aria-live="polite" className="monei-card p-5">
            {isLoading ? (
              <div role="status" className="space-y-3">
                <div className="flex items-center gap-2.5">
                  <span
                    aria-hidden="true"
                    className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
                  />
                  <p className="text-base font-semibold text-monei-text">Conectando con la API…</p>
                </div>
                <p className="text-sm text-monei-muted">
                  Estamos comprobando la conexión a través del proxy local.
                </p>
                <div aria-hidden="true" className="h-2 w-2/3 animate-pulse rounded-full bg-monei-elevated" />
              </div>
            ) : isError ? (
              <div role="alert" className="space-y-4">
                <div className="space-y-2">
                  <span className="inline-flex items-center rounded-full border border-monei-expense/30 bg-monei-expense/15 px-3 py-1 text-xs font-semibold text-monei-expense">
                    Sin conexión
                  </span>
                  <p className="text-base font-semibold text-monei-text">
                    No pudimos conectar con la API
                  </p>
                  <p className="text-sm text-monei-muted">
                    Revisa que el servidor esté encendido e intenta de nuevo.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => void refetch()}
                  disabled={isFetching}
                  className="monei-btn-primary w-full px-4 py-3 text-base"
                >
                  {isFetching ? 'Reintentando…' : 'Reintentar'}
                </button>
              </div>
            ) : isEmptyOrInvalid ? (
              <div role="status" className="space-y-4">
                <div className="space-y-2">
                  <span className="inline-flex items-center rounded-full border border-amber-400/30 bg-amber-400/15 px-3 py-1 text-xs font-semibold text-amber-300">
                    Estado incompleto
                  </span>
                  <p className="text-base font-semibold text-monei-text">
                    No recibimos un estado válido de la API
                  </p>
                  <p className="text-sm text-monei-muted">
                    La respuesta no confirmó el estado esperado. Intenta verificar de nuevo.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => void refetch()}
                  disabled={isFetching}
                  className="monei-btn-primary w-full px-4 py-3 text-base"
                >
                  {isFetching ? 'Verificando…' : 'Reintentar'}
                </button>
              </div>
            ) : (
              <div className="space-y-4">
                <div className="space-y-2">
                  <span className="inline-flex items-center gap-1.5 rounded-full border border-monei-income/30 bg-monei-income/15 px-3 py-1 text-xs font-semibold text-monei-income">
                    <span aria-hidden="true">✓</span>
                    En línea
                  </span>
                  <p className="text-lg font-semibold text-monei-text">API conectada</p>
                  <p className="text-sm text-monei-muted">
                    Estado reportado por{' '}
                    <code className="rounded-md bg-monei-elevated px-1.5 py-0.5 font-mono text-xs text-monei-lime">
                      /health
                    </code>
                    : <strong className="font-semibold text-monei-text">{data?.status}</strong>
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => void refetch()}
                  disabled={isFetching}
                  className="monei-btn-secondary w-full px-4 py-3 text-base"
                >
                  {isFetching ? 'Verificando…' : 'Verificar de nuevo'}
                </button>
              </div>
            )}
          </section>
        </div>

        <footer className="space-y-3 text-center text-xs text-monei-muted">
          {!auth?.user ? (
            <div className="flex flex-wrap items-center justify-center gap-3">
              <Link to="/login" className="monei-btn-primary px-5 text-sm">
                Iniciar sesión
              </Link>
              <Link to="/registro" className="monei-btn-secondary px-5 text-sm">
                Crear cuenta
              </Link>
            </div>
          ) : null}
          <p>Base PWA móvil primero (360 px) · HU-1.1</p>
        </footer>
      </div>
    </main>
  );
}
