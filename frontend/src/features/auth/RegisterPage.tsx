import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useNavigate } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { registerUser } from './authApi';
import { registerSchema, type RegisterFormValues } from './registerSchema';

export function RegisterPage() {
  const navigate = useNavigate();
  const [serverError, setServerError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<RegisterFormValues>({
    resolver: zodResolver(registerSchema),
    defaultValues: {
      name: '',
      email: '',
      password: '',
      confirmPassword: '',
    },
  });

  const onSubmit = async (values: RegisterFormValues) => {
    setServerError(null);
    try {
      const response = await registerUser({
        name: values.name,
        email: values.email,
        password: values.password,
      });
      navigate('/revisa-tu-correo', { state: { email: response.email } });
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
      } else {
        setServerError('No pudimos crear tu cuenta en este momento. Intenta de nuevo.');
      }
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
          <h1 className="text-2xl font-bold tracking-tight text-monei-text">Crea tu cuenta</h1>
          <p className="text-sm text-monei-muted">
            Usa tu correo real. Te enviaremos un enlace para confirmar tu cuenta.
          </p>
        </header>

        <section className="monei-card p-6">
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
              <label htmlFor="name" className="block text-sm font-medium text-monei-text">
                Nombre
              </label>
              <input
                id="name"
                type="text"
                autoComplete="name"
                className="monei-input px-3.5 py-2.5 text-base"
                placeholder="Tu nombre"
                aria-invalid={errors.name ? 'true' : 'false'}
                {...register('name')}
              />
              {errors.name ? (
                <p role="alert" className="text-sm text-monei-expense">
                  {errors.name.message}
                </p>
              ) : null}
            </div>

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
                autoComplete="new-password"
                className="monei-input px-3.5 py-2.5 text-base"
                placeholder="Mínimo 8 caracteres"
                aria-invalid={errors.password ? 'true' : 'false'}
                {...register('password')}
              />
              {errors.password ? (
                <p role="alert" className="text-sm text-monei-expense">
                  {errors.password.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-1.5">
              <label
                htmlFor="confirmPassword"
                className="block text-sm font-medium text-monei-text"
              >
                Confirmar contraseña
              </label>
              <input
                id="confirmPassword"
                type="password"
                autoComplete="new-password"
                className="monei-input px-3.5 py-2.5 text-base"
                placeholder="Repite tu contraseña"
                aria-invalid={errors.confirmPassword ? 'true' : 'false'}
                {...register('confirmPassword')}
              />
              {errors.confirmPassword ? (
                <p role="alert" className="text-sm text-monei-expense">
                  {errors.confirmPassword.message}
                </p>
              ) : null}
            </div>

            <button
              type="submit"
              disabled={isSubmitting}
              className="monei-btn-primary w-full px-4 py-3 text-base"
            >
              {isSubmitting ? 'Creando cuenta…' : 'Crear cuenta'}
            </button>
          </form>
        </section>
      </div>
    </main>
  );
}
