import { Link } from 'react-router-dom';
import { ProfileMenu } from '../auth/ProfileMenu';
import { useOptionalAuth } from '../auth/useAuth';
import { useHealthQuery } from './useHealthQuery';

export function HealthStatusPage() {
  const auth = useOptionalAuth();
  const { data, isLoading, isError, isFetching, refetch } = useHealthQuery();

  const isConnected = data?.status === 'UP';
  const isEmptyOrInvalid = !isLoading && !isError && !isConnected;

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-between px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="flex items-start justify-between gap-3">
          <div className="space-y-1">
            <p className="text-sm font-semibold uppercase tracking-wide text-teal-700">Monei</p>
            <h1 className="text-2xl font-bold text-slate-900">Estado del servicio</h1>
            <p className="text-sm text-slate-600">
              Verificación inicial entre la aplicación web y la API.
            </p>
          </div>
          <ProfileMenu />
        </header>

        <section
          aria-live="polite"
          className="my-6 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
        >
          {isLoading ? (
            <div role="status" className="space-y-2">
              <p className="text-base font-medium text-slate-800">Conectando con la API…</p>
              <p className="text-sm text-slate-500">
                Estamos comprobando la conexión a través del proxy local.
              </p>
            </div>
          ) : isError ? (
            <div role="alert" className="space-y-4">
              <div className="space-y-1">
                <span className="inline-flex items-center rounded-full bg-red-100 px-3 py-1 text-xs font-semibold text-red-800">
                  Sin conexión
                </span>
                <p className="text-base font-semibold text-slate-900">
                  No pudimos conectar con la API
                </p>
                <p className="text-sm text-slate-600">
                  Revisa que el servidor esté encendido e intenta de nuevo.
                </p>
              </div>
              <button
                type="button"
                onClick={() => void refetch()}
                disabled={isFetching}
                className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
              >
                {isFetching ? 'Reintentando…' : 'Reintentar'}
              </button>
            </div>
          ) : isEmptyOrInvalid ? (
            <div role="status" className="space-y-4">
              <div className="space-y-1">
                <span className="inline-flex items-center rounded-full bg-amber-100 px-3 py-1 text-xs font-semibold text-amber-800">
                  Estado incompleto
                </span>
                <p className="text-base font-semibold text-slate-900">
                  No recibimos un estado válido de la API
                </p>
                <p className="text-sm text-slate-600">
                  La respuesta no confirmó el estado esperado. Intenta verificar de nuevo.
                </p>
              </div>
              <button
                type="button"
                onClick={() => void refetch()}
                disabled={isFetching}
                className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
              >
                {isFetching ? 'Verificando…' : 'Reintentar'}
              </button>
            </div>
          ) : (
            <div className="space-y-4">
              <div className="space-y-1">
                <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-100 px-3 py-1 text-xs font-semibold text-emerald-800">
                  <span aria-hidden="true">✓</span>
                  En línea
                </span>
                <p className="text-lg font-semibold text-slate-900">API conectada</p>
                <p className="text-sm text-slate-600">
                  Estado reportado por <code className="font-mono text-xs">/health</code>:{' '}
                  <strong className="font-semibold text-slate-800">{data?.status}</strong>
                </p>
              </div>
              <button
                type="button"
                onClick={() => void refetch()}
                disabled={isFetching}
                className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-4 py-3 text-base font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
              >
                {isFetching ? 'Verificando…' : 'Verificar de nuevo'}
              </button>
            </div>
          )}
        </section>

        <footer className="space-y-2 text-center text-xs text-slate-500">
          {auth?.user ? (
            <div className="space-y-2">
              <div className="rounded-xl border border-teal-200 bg-teal-50 px-4 py-2.5 text-sm text-teal-900">
                Sesión activa: <strong className="font-semibold">{auth.user.name}</strong> ({auth.user.email})
              </div>
              <div className="grid grid-cols-2 gap-2">
                <Link
                  to="/cuentas"
                  className="inline-flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  Mis cuentas
                </Link>
                <Link
                  to="/categorias"
                  className="inline-flex min-h-11 w-full items-center justify-center rounded-xl border border-teal-700 bg-white px-4 py-2.5 text-sm font-semibold text-teal-700 transition hover:bg-teal-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  Categorías
                </Link>
              </div>
              <div className="grid grid-cols-2 gap-2">
                <Link
                  to="/movimientos"
                  className="inline-flex min-h-11 w-full items-center justify-center rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  Movimientos
                </Link>
                <Link
                  to="/movimientos/nuevo"
                  className="inline-flex min-h-11 w-full items-center justify-center rounded-xl border border-teal-700 bg-teal-50 px-4 py-2.5 text-sm font-semibold text-teal-800 transition hover:bg-teal-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  + Nuevo movimiento
                </Link>
              </div>
            </div>
          ) : (
            <div className="flex flex-wrap items-center justify-center gap-2">
              <Link
                to="/login"
                className="inline-flex min-h-11 items-center justify-center rounded-xl px-4 text-sm font-semibold text-teal-700 hover:underline"
              >
                Iniciar sesión
              </Link>
              <Link
                to="/registro"
                className="inline-flex min-h-11 items-center justify-center rounded-xl px-4 text-sm font-semibold text-teal-700 hover:underline"
              >
                Crear cuenta
              </Link>
            </div>
          )}
          <p>Base PWA móvil primero (360 px) · HU-1.1</p>
        </footer>
      </div>
    </main>
  );
}
