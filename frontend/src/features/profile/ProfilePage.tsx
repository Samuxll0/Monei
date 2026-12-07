import { zodResolver } from '@hookform/resolvers/zod';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { getCurrentUser } from '../auth/authApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import { useAuth } from '../auth/useAuth';
import { changePassword, updateProfileName } from './profileApi';
import {
  changePasswordSchema,
  updateNameSchema,
  type ChangePasswordFormValues,
  type UpdateNameFormValues,
} from './profileSchemas';

function getProfileInitials(name?: string): string {
  if (!name) {
    return 'M';
  }
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) {
    return 'M';
  }
  if (parts.length === 1) {
    return (parts[0] ?? '').slice(0, 2).toUpperCase() || 'M';
  }
  return `${(parts[0] ?? '').charAt(0)}${(parts[1] ?? '').charAt(0)}`.toUpperCase() || 'M';
}

export function ProfilePage() {
  const { user, updateUser } = useAuth();
  const queryClient = useQueryClient();

  const [nameFeedback, setNameFeedback] = useState<string | null>(null);
  const [nameError, setNameError] = useState<string | null>(null);
  const [passwordFeedback, setPasswordFeedback] = useState<string | null>(null);
  const [passwordError, setPasswordError] = useState<string | null>(null);

  const profileQuery = useQuery({
    queryKey: ['users', 'me'],
    queryFn: getCurrentUser,
    initialData: user ?? undefined,
  });

  const activeProfile = profileQuery.data ?? user;

  const nameForm = useForm<UpdateNameFormValues>({
    resolver: zodResolver(updateNameSchema),
    defaultValues: {
      name: activeProfile?.name ?? '',
    },
  });

  useEffect(() => {
    if (activeProfile?.name) {
      nameForm.reset({ name: activeProfile.name });
    }
  }, [activeProfile?.name, nameForm]);

  const passwordForm = useForm<ChangePasswordFormValues>({
    resolver: zodResolver(changePasswordSchema),
    defaultValues: {
      currentPassword: '',
      newPassword: '',
      confirmNewPassword: '',
    },
  });

  const onSubmitName = async (values: UpdateNameFormValues) => {
    setNameFeedback(null);
    setNameError(null);
    try {
      const updated = await updateProfileName(values.name);
      updateUser(updated);
      queryClient.setQueryData(['users', 'me'], updated);
      setNameFeedback('Tu nombre quedó actualizado.');
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setNameError(error.message);
      } else {
        setNameError('No pudimos actualizar tu nombre. Intenta de nuevo.');
      }
    }
  };

  const onSubmitPassword = async (values: ChangePasswordFormValues) => {
    setPasswordFeedback(null);
    setPasswordError(null);
    try {
      const response = await changePassword({
        currentPassword: values.currentPassword,
        newPassword: values.newPassword,
      });
      passwordForm.reset();
      setPasswordFeedback(
        `${response.message} Cerramos tus otras sesiones activas por seguridad.`,
      );
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setPasswordError(error.message);
      } else {
        setPasswordError('No pudimos cambiar tu contraseña. Intenta de nuevo.');
      }
    }
  };

  const initials = getProfileInitials(activeProfile?.name);

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pt-6 pb-28 sm:max-w-lg sm:pt-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ← Volver al inicio
            </Link>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">Mi perfil</h1>
            <p className="text-sm text-monei-muted">
              Actualiza tu nombre o cambia tu contraseña cuando lo necesites.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {profileQuery.isLoading && !activeProfile ? (
          <section role="status" className="monei-card space-y-3 p-5">
            <div className="flex items-center gap-2.5">
              <span
                aria-hidden="true"
                className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
              />
              <p className="text-base font-semibold text-monei-text">Cargando tu perfil…</p>
            </div>
            <div aria-hidden="true" className="h-2 w-2/3 animate-pulse rounded-full bg-monei-elevated" />
          </section>
        ) : profileQuery.isError && !activeProfile ? (
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
            <div className="space-y-1">
              <p className="text-base font-semibold text-monei-text">
                No pudimos cargar tu perfil
              </p>
              <p className="text-sm text-monei-muted">Intenta de nuevo en un momento.</p>
            </div>
            <button
              type="button"
              onClick={() => void profileQuery.refetch()}
              className="monei-btn-primary w-full px-4 py-3 text-base"
            >
              Reintentar
            </button>
          </section>
        ) : (
          <div className="space-y-6">
            <section className="monei-card-forest p-6 text-center">
              <div
                aria-hidden="true"
                className="mx-auto flex h-20 w-20 items-center justify-center rounded-full bg-monei-bg/45 text-2xl font-bold text-monei-lime ring-2 ring-monei-lime/70"
              >
                {initials}
              </div>
              {activeProfile?.name ? (
                <p className="mt-3 text-xl font-bold tracking-tight text-monei-text">
                  {activeProfile.name}
                </p>
              ) : null}
              {activeProfile?.email ? (
                <p className="mt-0.5 text-sm text-monei-text/75">{activeProfile.email}</p>
              ) : null}
            </section>

            <section className="monei-card flex flex-col gap-3 p-5 sm:flex-row sm:items-center sm:justify-between">
              <div className="space-y-0.5">
                <h2 className="text-base font-semibold text-monei-text">
                  Preferencias y moneda principal
                </h2>
                <p className="text-xs text-monei-muted">
                  Elige si quieres ver tus montos en COP, USD o EUR.
                </p>
              </div>
              <Link
                to="/configuracion"
                className="monei-btn-primary min-h-11 shrink-0 px-4 py-2.5 text-sm"
              >
                Configurar moneda
              </Link>
            </section>

            <section className="monei-card p-5">
              <div className="flex items-center gap-3">
                <span
                  aria-hidden="true"
                  className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-monei-border bg-monei-elevated text-monei-lime"
                >
                  <svg
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="1.9"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    className="h-5 w-5"
                  >
                    <path d="M12 20h9" />
                    <path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4Z" />
                  </svg>
                </span>
                <h2 className="text-lg font-semibold text-monei-text">Datos personales</h2>
              </div>

              {nameFeedback ? (
                <div
                  role="status"
                  className="mt-3 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
                >
                  {nameFeedback}
                </div>
              ) : null}

              {nameError ? (
                <div
                  role="alert"
                  className="mt-3 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {nameError}
                </div>
              ) : null}

              <form
                noValidate
                onSubmit={nameForm.handleSubmit(onSubmitName)}
                className="mt-4 space-y-4"
              >
                <div className="space-y-1.5">
                  <label
                    htmlFor="profile-email"
                    className="block text-sm font-medium text-monei-text"
                  >
                    Correo electrónico
                  </label>
                  <input
                    id="profile-email"
                    type="email"
                    readOnly
                    aria-readonly="true"
                    value={activeProfile?.email ?? ''}
                    className="min-h-11 w-full rounded-2xl border border-monei-border bg-monei-bg/60 px-3.5 py-2.5 text-base text-monei-muted focus:outline-none"
                  />
                  <p className="text-xs text-monei-muted">
                    El correo no se puede cambiar en esta versión.
                  </p>
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="profile-name" className="block text-sm font-medium text-monei-text">
                    Nombre
                  </label>
                  <input
                    id="profile-name"
                    type="text"
                    autoComplete="name"
                    className="monei-input px-3.5 py-2.5 text-base"
                    aria-invalid={nameForm.formState.errors.name ? 'true' : 'false'}
                    {...nameForm.register('name')}
                  />
                  {nameForm.formState.errors.name ? (
                    <p role="alert" className="text-sm text-monei-expense">
                      {nameForm.formState.errors.name.message}
                    </p>
                  ) : null}
                </div>

                <button
                  type="submit"
                  disabled={nameForm.formState.isSubmitting}
                  className="monei-btn-primary w-full px-4 py-3 text-base"
                >
                  {nameForm.formState.isSubmitting ? 'Guardando…' : 'Guardar nombre'}
                </button>
              </form>
            </section>

            <section className="monei-card p-5">
              <div className="flex items-start gap-3">
                <span
                  aria-hidden="true"
                  className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-monei-border bg-monei-elevated text-monei-lime"
                >
                  <svg
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth="1.9"
                    strokeLinecap="round"
                    strokeLinejoin="round"
                    className="h-5 w-5"
                  >
                    <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10Z" />
                  </svg>
                </span>
                <div>
                  <h2 className="text-lg font-semibold text-monei-text">Cambiar contraseña</h2>
                  <p className="mt-1 text-sm text-monei-muted">
                    Al cambiarla, cerraremos las sesiones en otros dispositivos.
                  </p>
                </div>
              </div>

              {passwordFeedback ? (
                <div
                  role="status"
                  className="mt-3 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
                >
                  {passwordFeedback}
                </div>
              ) : null}

              {passwordError ? (
                <div
                  role="alert"
                  className="mt-3 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {passwordError}
                </div>
              ) : null}

              <form
                noValidate
                onSubmit={passwordForm.handleSubmit(onSubmitPassword)}
                className="mt-4 space-y-4"
              >
                <div className="space-y-1.5">
                  <label
                    htmlFor="currentPassword"
                    className="block text-sm font-medium text-monei-text"
                  >
                    Contraseña actual
                  </label>
                  <input
                    id="currentPassword"
                    type="password"
                    autoComplete="current-password"
                    className="monei-input px-3.5 py-2.5 text-base"
                    aria-invalid={passwordForm.formState.errors.currentPassword ? 'true' : 'false'}
                    {...passwordForm.register('currentPassword')}
                  />
                  {passwordForm.formState.errors.currentPassword ? (
                    <p role="alert" className="text-sm text-monei-expense">
                      {passwordForm.formState.errors.currentPassword.message}
                    </p>
                  ) : null}
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="newPassword" className="block text-sm font-medium text-monei-text">
                    Nueva contraseña
                  </label>
                  <input
                    id="newPassword"
                    type="password"
                    autoComplete="new-password"
                    className="monei-input px-3.5 py-2.5 text-base"
                    placeholder="Mínimo 8 caracteres"
                    aria-invalid={passwordForm.formState.errors.newPassword ? 'true' : 'false'}
                    {...passwordForm.register('newPassword')}
                  />
                  {passwordForm.formState.errors.newPassword ? (
                    <p role="alert" className="text-sm text-monei-expense">
                      {passwordForm.formState.errors.newPassword.message}
                    </p>
                  ) : null}
                </div>

                <div className="space-y-1.5">
                  <label
                    htmlFor="confirmNewPassword"
                    className="block text-sm font-medium text-monei-text"
                  >
                    Confirmar nueva contraseña
                  </label>
                  <input
                    id="confirmNewPassword"
                    type="password"
                    autoComplete="new-password"
                    className="monei-input px-3.5 py-2.5 text-base"
                    placeholder="Repite tu nueva contraseña"
                    aria-invalid={
                      passwordForm.formState.errors.confirmNewPassword ? 'true' : 'false'
                    }
                    {...passwordForm.register('confirmNewPassword')}
                  />
                  {passwordForm.formState.errors.confirmNewPassword ? (
                    <p role="alert" className="text-sm text-monei-expense">
                      {passwordForm.formState.errors.confirmNewPassword.message}
                    </p>
                  ) : null}
                </div>

                <button
                  type="submit"
                  disabled={passwordForm.formState.isSubmitting}
                  className="monei-btn-primary w-full px-4 py-3 text-base"
                >
                  {passwordForm.formState.isSubmitting
                    ? 'Actualizando contraseña…'
                    : 'Cambiar contraseña'}
                </button>
              </form>
            </section>
          </div>
        )}
      </div>
    </main>
  );
}
