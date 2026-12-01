import { useEffect, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { resendVerification } from './authApi';

interface LocationState {
  email?: string;
}

const COOLDOWN_SECONDS = 60;

export function CheckEmailPage() {
  const location = useLocation();
  const state = (location.state as LocationState | null) ?? null;
  const initialEmail = state?.email ?? '';

  const [email, setEmail] = useState(initialEmail);
  const [cooldown, setCooldown] = useState(initialEmail ? COOLDOWN_SECONDS : 0);
  const [isSending, setIsSending] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  useEffect(() => {
    if (cooldown <= 0) {
      return;
    }
    const timer = window.setInterval(() => {
      setCooldown((prev) => (prev <= 1 ? 0 : prev - 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [cooldown]);

  const handleResend = async () => {
    const trimmed = email.trim();
    if (!trimmed) {
      setErrorMessage('Ingresa el correo con el que te registraste para reenviar el enlace.');
      return;
    }

    setErrorMessage(null);
    setFeedback(null);
    setIsSending(true);
    try {
      const response = await resendVerification(trimmed);
      setFeedback(response.message);
      setCooldown(COOLDOWN_SECONDS);
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setErrorMessage(error.message);
      } else {
        setErrorMessage('No pudimos reenviar el correo. Intenta de nuevo en un momento.');
      }
    } finally {
      setIsSending(false);
    }
  };

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6 sm:py-10">
        <header className="mb-6 space-y-1">
          <p className="text-sm font-semibold uppercase tracking-wide text-teal-700">Monei</p>
          <h1 className="text-2xl font-bold text-slate-900">Revisa tu correo</h1>
          <p className="text-sm text-slate-600">
            Abre el enlace que enviamos para activar tu cuenta.
          </p>
        </header>

        <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          {initialEmail ? (
            <p className="text-sm leading-relaxed text-slate-700">
              Enviamos un enlace de verificación a{' '}
              <strong className="break-all font-semibold text-slate-900">{initialEmail}</strong>. El
              enlace vence en 24 horas.
            </p>
          ) : (
            <div className="space-y-2">
              <p className="text-sm text-slate-700">
                Si ya te registraste y no recibiste el enlace, escribe tu correo para enviarte uno
                nuevo.
              </p>
              <label htmlFor="resend-email" className="block text-sm font-medium text-slate-800">
                Correo electrónico
              </label>
              <input
                id="resend-email"
                type="email"
                inputMode="email"
                autoComplete="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="tu@correo.com"
                className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
              />
            </div>
          )}

          <div className="rounded-xl bg-slate-100 px-4 py-3 text-sm text-slate-700">
            Si no ves el mensaje en unos minutos, revisa tu carpeta de{' '}
            <strong className="font-semibold">spam</strong> o correo no deseado.
          </div>

          {feedback ? (
            <div
              role="status"
              className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
            >
              {feedback}
            </div>
          ) : null}

          {errorMessage ? (
            <div
              role="alert"
              className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
            >
              {errorMessage}
            </div>
          ) : null}

          <div className="space-y-3 pt-1">
            <button
              type="button"
              onClick={() => void handleResend()}
              disabled={isSending || cooldown > 0}
              className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
            >
              {isSending
                ? 'Enviando correo…'
                : cooldown > 0
                  ? `Reenviar correo (${cooldown} s)`
                  : 'Reenviar correo'}
            </button>

            <Link
              to="/registro"
              className="flex min-h-11 w-full items-center justify-center rounded-xl border border-slate-300 bg-white px-4 py-3 text-base font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Usar otro correo
            </Link>
          </div>
        </section>
      </div>
    </main>
  );
}
