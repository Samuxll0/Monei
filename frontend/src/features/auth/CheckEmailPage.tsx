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
          <h1 className="text-2xl font-bold tracking-tight text-monei-text">Revisa tu correo</h1>
          <p className="text-sm text-monei-muted">
            Abre el enlace que enviamos para activar tu cuenta.
          </p>
        </header>

        <section className="monei-card space-y-4 p-6">
          {initialEmail ? (
            <p className="text-sm leading-relaxed text-monei-text/90">
              Enviamos un enlace de verificación a{' '}
              <strong className="break-all font-semibold text-monei-text">{initialEmail}</strong>.
              El enlace vence en 24 horas.
            </p>
          ) : (
            <div className="space-y-2">
              <p className="text-sm text-monei-text/90">
                Si ya te registraste y no recibiste el enlace, escribe tu correo para enviarte uno
                nuevo.
              </p>
              <label htmlFor="resend-email" className="block text-sm font-medium text-monei-text">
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
                className="monei-input px-3.5 py-2.5 text-base"
              />
            </div>
          )}

          <div className="rounded-2xl border border-monei-border bg-monei-elevated px-4 py-3 text-sm text-monei-muted">
            Si no ves el mensaje en unos minutos, revisa tu carpeta de{' '}
            <strong className="font-semibold text-monei-text">spam</strong> o correo no deseado.
          </div>

          {feedback ? (
            <div
              role="status"
              className="rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
            >
              {feedback}
            </div>
          ) : null}

          {errorMessage ? (
            <div
              role="alert"
              className="rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
            >
              {errorMessage}
            </div>
          ) : null}

          <div className="space-y-3 pt-1">
            <button
              type="button"
              onClick={() => void handleResend()}
              disabled={isSending || cooldown > 0}
              className="monei-btn-primary w-full px-4 py-3 text-base"
            >
              {isSending
                ? 'Enviando correo…'
                : cooldown > 0
                  ? `Reenviar correo (${cooldown} s)`
                  : 'Reenviar correo'}
            </button>

            <Link to="/registro" className="monei-btn-secondary w-full px-4 py-3 text-base">
              Usar otro correo
            </Link>
          </div>
        </section>
      </div>
    </main>
  );
}
