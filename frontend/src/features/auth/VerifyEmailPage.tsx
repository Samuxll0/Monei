import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { verifyEmailOnce } from './authApi';

type VerifyState =
  | { status: 'loading' }
  | { status: 'success'; message: string }
  | { status: 'error'; message: string };

export function VerifyEmailPage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token')?.trim() ?? '';

  const [state, setState] = useState<VerifyState>(() =>
    token
      ? { status: 'loading' }
      : {
          status: 'error',
          message: 'El enlace de verificación está incompleto o no es válido.',
        },
  );

  useEffect(() => {
    if (!token) {
      return;
    }

    let cancelled = false;

    verifyEmailOnce(token)
      .then((response) => {
        if (!cancelled) {
          setState({ status: 'success', message: response.message });
        }
      })
      .catch((error) => {
        if (cancelled) {
          return;
        }
        if (error instanceof ApiRequestError) {
          setState({ status: 'error', message: error.message });
        } else {
          setState({
            status: 'error',
            message: 'No pudimos verificar tu correo. Intenta pedir un enlace nuevo.',
          });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [token]);

  return (
    <main className="min-h-dvh bg-monei-bg bg-[radial-gradient(ellipse_at_top,_rgba(27,58,43,0.35),_transparent_60%)] text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6 sm:py-10">
        <header className="mb-6 space-y-2">
          <div className="flex items-center gap-2.5">
            <span
              aria-hidden="true"
              className="flex h-10 w-10 items-center justify-center rounded-2xl bg-monei-lime text-base font-extrabold text-monei-on-lime shadow-[var(--monei-shadow-lime)]"
            >
              M
            </span>
            <p className="text-xs font-semibold uppercase tracking-[0.18em] text-monei-lime">
              Monei
            </p>
          </div>
          <h1 className="text-2xl font-bold tracking-tight text-monei-text">
            Verificación de correo
          </h1>
        </header>

        <section className="monei-card p-6">
          {state.status === 'loading' ? (
            <div role="status" className="space-y-3">
              <div className="flex items-center gap-2.5">
                <span
                  aria-hidden="true"
                  className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
                />
                <p className="text-base font-semibold text-monei-text">Verificando tu correo…</p>
              </div>
              <p className="text-sm text-monei-muted">
                Espera un momento mientras confirmamos tu enlace.
              </p>
              <div aria-hidden="true" className="h-2 w-2/3 animate-pulse rounded-full bg-monei-elevated" />
            </div>
          ) : state.status === 'success' ? (
            <div className="space-y-4">
              <span className="inline-flex items-center gap-1.5 rounded-full border border-monei-income/30 bg-monei-income/15 px-3 py-1 text-xs font-semibold text-monei-income">
                <span aria-hidden="true">✓</span>
                Cuenta activada
              </span>
              <p className="text-base font-semibold text-monei-text">
                Correo verificado, ya puedes iniciar sesión
              </p>
              <Link to="/login" className="monei-btn-primary w-full px-4 py-3 text-base">
                Iniciar sesión
              </Link>
            </div>
          ) : (
            <div role="alert" className="space-y-4">
              <span className="inline-flex items-center rounded-full border border-monei-expense/30 bg-monei-expense/15 px-3 py-1 text-xs font-semibold text-monei-expense">
                No se pudo verificar
              </span>
              <p className="text-base font-semibold text-monei-text">
                El enlace venció o ya se usó
              </p>
              <p className="text-sm text-monei-muted">{state.message}</p>
              <Link
                to="/revisa-tu-correo"
                className="monei-btn-primary w-full px-4 py-3 text-base"
              >
                Pedir otro enlace
              </Link>
            </div>
          )}
        </section>
      </div>
    </main>
  );
}
