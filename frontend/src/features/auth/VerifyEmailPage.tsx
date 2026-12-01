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
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6 sm:py-10">
        <header className="mb-6 space-y-1">
          <p className="text-sm font-semibold uppercase tracking-wide text-teal-700">Monei</p>
          <h1 className="text-2xl font-bold text-slate-900">Verificación de correo</h1>
        </header>

        <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          {state.status === 'loading' ? (
            <div role="status" className="space-y-2">
              <p className="text-base font-semibold text-slate-900">Verificando tu correo…</p>
              <p className="text-sm text-slate-600">
                Espera un momento mientras confirmamos tu enlace.
              </p>
            </div>
          ) : state.status === 'success' ? (
            <div className="space-y-4">
              <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-100 px-3 py-1 text-xs font-semibold text-emerald-800">
                <span aria-hidden="true">✓</span>
                Cuenta activada
              </span>
              <p className="text-base font-semibold text-slate-900">
                Correo verificado, ya puedes iniciar sesión
              </p>
              <Link
                to="/login"
                className="flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
              >
                Iniciar sesión
              </Link>
            </div>
          ) : (
            <div role="alert" className="space-y-4">
              <span className="inline-flex items-center rounded-full bg-red-100 px-3 py-1 text-xs font-semibold text-red-800">
                No se pudo verificar
              </span>
              <p className="text-base font-semibold text-slate-900">
                El enlace venció o ya se usó
              </p>
              <p className="text-sm text-slate-600">{state.message}</p>
              <Link
                to="/revisa-tu-correo"
                className="flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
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
