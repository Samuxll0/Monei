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
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6 sm:py-10">
        <header className="mb-6 space-y-1">
          <p className="text-sm font-semibold uppercase tracking-wide text-teal-700">Monei</p>
          <h1 className="text-2xl font-bold text-slate-900">Inicia sesión</h1>
          <p className="text-sm text-slate-600">
            Ingresa con tu correo verificado para acceder a tus cuentas.
          </p>
        </header>

        <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          {unverifiedEmail ? (
            <div
              role="alert"
              className="mb-4 space-y-3 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900"
            >
              <p className="font-semibold">Tu cuenta aún no está verificada.</p>
              <p>
                Revisa tu bandeja de entrada o carpeta de spam en{' '}
                <strong className="break-all">{unverifiedEmail}</strong> para activar tu cuenta.
              </p>
              <button
                type="button"
                onClick={() => void handleResend()}
                disabled={isResending}
                className="min-h-11 w-full rounded-xl border border-amber-400 bg-white px-4 py-2.5 text-sm font-semibold text-amber-900 transition hover:bg-amber-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
              >
                {isResending ? 'Reenviando correo…' : 'Reenviar correo'}
              </button>
            </div>
          ) : null}

          {resendFeedback ? (
            <div
              role="status"
              className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
            >
              {resendFeedback}
            </div>
          ) : null}

          {serverError ? (
            <div
              role="alert"
              className="mb-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
            >
              {serverError}
            </div>
          ) : null}

          <form noValidate onSubmit={handleSubmit(onSubmit)} className="space-y-4">
            <div className="space-y-1.5">
              <label htmlFor="email" className="block text-sm font-medium text-slate-800">
                Correo electrónico
              </label>
              <input
                id="email"
                type="email"
                inputMode="email"
                autoComplete="email"
                className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                placeholder="tu@correo.com"
                aria-invalid={errors.email ? 'true' : 'false'}
                {...register('email')}
              />
              {errors.email ? (
                <p role="alert" className="text-sm text-red-700">
                  {errors.email.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-1.5">
              <label htmlFor="password" className="block text-sm font-medium text-slate-800">
                Contraseña
              </label>
              <input
                id="password"
                type="password"
                autoComplete="current-password"
                className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                placeholder="Tu contraseña"
                aria-invalid={errors.password ? 'true' : 'false'}
                {...register('password')}
              />
              {errors.password ? (
                <p role="alert" className="text-sm text-red-700">
                  {errors.password.message}
                </p>
              ) : null}
            </div>

            <button
              type="submit"
              disabled={isSubmitting}
              className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
            >
              {isSubmitting ? 'Iniciando sesión…' : 'Iniciar sesión'}
            </button>
          </form>

          <div className="mt-4 flex flex-col items-center gap-1 border-t border-slate-100 pt-4 text-center">
            <Link
              to="/recuperar"
              className="inline-flex min-h-11 items-center justify-center rounded-xl px-4 text-sm font-semibold text-teal-700 hover:underline"
            >
              ¿Olvidaste tu contraseña?
            </Link>
            <Link
              to="/registro"
              className="inline-flex min-h-11 items-center justify-center rounded-xl px-4 text-sm font-semibold text-teal-700 hover:underline"
            >
              ¿No tienes cuenta? Crear cuenta
            </Link>
          </div>
        </section>
      </div>
    </main>
  );
}
