import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { resendVerification } from './authApi';
import { loginSchema, type LoginFormValues } from './loginSchema';
import { useAuth } from './useAuth';

function resolvePostLoginRedirect(state: unknown): string {
  const from = (state as { from?: unknown } | null)?.from;
  if (typeof from !== 'string') {
    return '/';
  }
  if (!from.startsWith('/') || from.startsWith('//')) {
    return '/';
  }
  if (from === '/login' || from.startsWith('/login?') || from.startsWith('/login#')) {
    return '/';
  }
  return from;
}

export function LoginPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { login } = useAuth();

  const [serverError, setServerError] = useState<string | null>(null);
  const [unverifiedEmail, setUnverifiedEmail] = useState<string | null>(null);
  const [resendFeedback, setResendFeedback] = useState<string | null>(null);
  const [isResending, setIsResending] = useState(false);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: {
      email: '',
      password: '',
    },
  });

  const onSubmit = async (values: LoginFormValues) => {
    setServerError(null);
    setUnverifiedEmail(null);
    setResendFeedback(null);
    try {
      await login(values.email, values.password);
      navigate(resolvePostLoginRedirect(location.state), { replace: true });
    } catch (error) {
      if (error instanceof ApiRequestError) {
        if (error.apiError?.code === 'EMAIL_NOT_VERIFIED') {
          setUnverifiedEmail(values.email.trim());
        } else {
          setServerError(error.message);
        }
      } else {
        setServerError('No pudimos iniciar sesión en este momento. Intenta de nuevo.');
      }
    }
  };

  const handleResend = async () => {
    if (!unverifiedEmail) {
      return;
    }
    setIsResending(true);
    setResendFeedback(null);
    try {
      const response = await resendVerification(unverifiedEmail);
      setResendFeedback(response.message);
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
      } else {
        setServerError('No pudimos reenviar el correo. Intenta de nuevo.');
      }
    } finally {
      setIsResending(false);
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
          <h1 className="text-2xl font-bold tracking-tight text-monei-text">Inicia sesión</h1>
          <p className="text-sm text-monei-muted">
            Ingresa con tu correo verificado para acceder a tus cuentas.
          </p>
        </header>

        <section className="monei-card p-6">
          {unverifiedEmail ? (
            <div
              role="alert"
              className="mb-4 space-y-3 rounded-2xl border border-amber-600/35 bg-amber-500/12 px-4 py-3.5 text-sm text-amber-950 dark:border-amber-400/35 dark:bg-amber-400/12 dark:text-amber-200"
            >
              <p className="font-semibold">Tu cuenta aún no está verificada.</p>
              <p>
                Revisa tu bandeja de entrada o carpeta de spam en{' '}
                <strong className="break-all text-monei-text">{unverifiedEmail}</strong> para
                activar tu cuenta.
              </p>
              <button
                type="button"
                onClick={() => void handleResend()}
                disabled={isResending}
                className="min-h-11 w-full rounded-2xl border border-amber-600/45 bg-amber-500/15 px-4 py-2.5 text-sm font-semibold text-amber-950 transition hover:bg-amber-500/25 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime disabled:opacity-60 dark:border-amber-400/45 dark:bg-amber-400/15 dark:text-amber-100 dark:hover:bg-amber-400/25"
              >
                {isResending ? 'Reenviando correo…' : 'Reenviar correo'}
              </button>
            </div>
          ) : null}

          {resendFeedback ? (
            <div
              role="status"
              className="mb-4 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
            >
              {resendFeedback}
            </div>
          ) : null}

          {serverError ? (
            <div
              role="alert"
              className="mb-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
            >
              {serverError}
            </div>
          ) : null}

          <form noValidate onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <div className="space-y-1.5">
              <label htmlFor="email" className="block text-sm font-medium text-monei-text">
                Correo electrónico
              </label>
              <input
                id="email"
                type="email"
                inputMode="email"
                autoComplete="email"
                className="monei-input px-3.5 py-2.5 text-base"
                placeholder="tu@correo.com"
                aria-invalid={errors.email ? 'true' : 'false'}
                {...register('email')}
              />
              {errors.email ? (
                <p role="alert" className="text-sm text-monei-expense">
                  {errors.email.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-1.5">
              <label htmlFor="password" className="block text-sm font-medium text-monei-text">
                Contraseña
              </label>
              <input
                id="password"
                type="password"
                autoComplete="current-password"
                className="monei-input px-3.5 py-2.5 text-base"
                placeholder="Tu contraseña"
                aria-invalid={errors.password ? 'true' : 'false'}
                {...register('password')}
              />
              {errors.password ? (
                <p role="alert" className="text-sm text-monei-expense">
                  {errors.password.message}
                </p>
              ) : null}
            </div>

            <button
              type="submit"
              disabled={isSubmitting}
              className="monei-btn-primary w-full px-4 py-3 text-base"
            >
              {isSubmitting ? 'Iniciando sesión…' : 'Iniciar sesión'}
            </button>
          </form>

          <div className="mt-5 flex flex-col items-center gap-1 border-t border-monei-border pt-4 text-center">
            <Link
              to="/recuperar"
              className="inline-flex min-h-11 items-center justify-center rounded-2xl px-4 text-sm font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ¿Olvidaste tu contraseña?
            </Link>
            <Link
              to="/registro"
              className="inline-flex min-h-11 items-center justify-center rounded-2xl px-4 text-sm font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ¿No tienes cuenta? Crear cuenta
            </Link>
          </div>
        </section>
      </div>
    </main>
  );
}
