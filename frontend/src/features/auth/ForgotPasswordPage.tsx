import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { forgotPassword } from './authApi';
import {
  forgotPasswordSchema,
  type ForgotPasswordFormValues,
} from './passwordResetSchemas';

export function ForgotPasswordPage() {
  const [serverError, setServerError] = useState<string | null>(null);
  const [submittedMessage, setSubmittedMessage] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<ForgotPasswordFormValues>({
    resolver: zodResolver(forgotPasswordSchema),
    defaultValues: {
      email: '',
    },
  });

  const onSubmit = async (values: ForgotPasswordFormValues) => {
    setServerError(null);
    try {
      const response = await forgotPassword(values.email);
      setSubmittedMessage(response.message);
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
      } else {
        setServerError('No pudimos procesar tu solicitud en este momento. Intenta de nuevo.');
      }
    }
  };

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6 sm:py-10">
        <header className="mb-6 space-y-1">
          <p className="text-sm font-semibold uppercase tracking-wide text-teal-700">Monei</p>
          <h1 className="text-2xl font-bold text-slate-900">Recuperar contraseña</h1>
          <p className="text-sm text-slate-600">
            Ingresa tu correo y te enviaremos un enlace válido por 30 minutos.
          </p>
        </header>

        <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          {submittedMessage ? (
            <div role="status" className="space-y-4">
              <div className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-900">
                <p className="font-semibold">Revisa tu bandeja de entrada</p>
                <p className="mt-1">{submittedMessage}</p>
              </div>
              <p className="rounded-xl bg-slate-100 px-4 py-3 text-sm text-slate-700">
                Si no ves el correo en unos minutos, revisa también la carpeta de{' '}
                <strong className="font-semibold">spam</strong>.
              </p>
              <Link
                to="/login"
                className="flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
              >
                Volver a iniciar sesión
              </Link>
            </div>
          ) : (
            <>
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

                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
                >
                  {isSubmitting ? 'Enviando enlace…' : 'Enviar enlace'}
                </button>
              </form>

              <div className="mt-4 border-t border-slate-100 pt-4 text-center">
                <Link
                  to="/login"
                  className="inline-flex min-h-11 items-center justify-center rounded-xl px-4 text-sm font-semibold text-teal-700 hover:underline"
                >
                  Volver a iniciar sesión
                </Link>
              </div>
            </>
          )}
        </section>
      </div>
    </main>
  );
}
