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

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-sm font-semibold text-teal-700 hover:underline"
            >
              ← Volver al inicio
            </Link>
            <h1 className="text-2xl font-bold text-slate-900">Mi perfil</h1>
            <p className="text-sm text-slate-600">
              Actualiza tu nombre o cambia tu contraseña cuando lo necesites.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {profileQuery.isLoading && !activeProfile ? (
          <section
            role="status"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <p className="text-base font-medium text-slate-800">Cargando tu perfil…</p>
          </section>
        ) : profileQuery.isError && !activeProfile ? (
          <section
            role="alert"
            className="space-y-4 rounded-2xl border border-red-200 bg-white p-5 shadow-sm"
          >
            <p className="text-base font-semibold text-slate-900">No pudimos cargar tu perfil</p>
            <p className="text-sm text-slate-600">Intenta de nuevo en un momento.</p>
            <button
              type="button"
              onClick={() => void profileQuery.refetch()}
              className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800"
            >
              Reintentar
            </button>
          </section>
        ) : (
          <div className="space-y-6">
            <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <h2 className="text-lg font-semibold text-slate-900">Datos personales</h2>

              {nameFeedback ? (
                <div
                  role="status"
                  className="mt-3 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
                >
                  {nameFeedback}
                </div>
              ) : null}

              {nameError ? (
                <div
                  role="alert"
                  className="mt-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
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
                  <label htmlFor="profile-email" className="block text-sm font-medium text-slate-800">
                    Correo electrónico
                  </label>
                  <input
                    id="profile-email"
                    type="email"
                    readOnly
                    aria-readonly="true"
                    value={activeProfile?.email ?? ''}
                    className="min-h-11 w-full rounded-xl border border-slate-200 bg-slate-100 px-3.5 py-2.5 text-base text-slate-600 focus:outline-none"
                  />
                  <p className="text-xs text-slate-500">
                    El correo no se puede cambiar en esta versión.
                  </p>
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="profile-name" className="block text-sm font-medium text-slate-800">
                    Nombre
                  </label>
                  <input
                    id="profile-name"
                    type="text"
                    autoComplete="name"
                    className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                    aria-invalid={nameForm.formState.errors.name ? 'true' : 'false'}
                    {...nameForm.register('name')}
                  />
                  {nameForm.formState.errors.name ? (
                    <p role="alert" className="text-sm text-red-700">
                      {nameForm.formState.errors.name.message}
                    </p>
                  ) : null}
                </div>

                <button
                  type="submit"
                  disabled={nameForm.formState.isSubmitting}
                  className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
                >
                  {nameForm.formState.isSubmitting ? 'Guardando…' : 'Guardar nombre'}
                </button>
              </form>
            </section>

            <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
              <h2 className="text-lg font-semibold text-slate-900">Cambiar contraseña</h2>
              <p className="mt-1 text-sm text-slate-600">
                Al cambiarla, cerraremos las sesiones en otros dispositivos.
              </p>

              {passwordFeedback ? (
                <div
                  role="status"
                  className="mt-3 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
                >
                  {passwordFeedback}
                </div>
              ) : null}

              {passwordError ? (
                <div
                  role="alert"
                  className="mt-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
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
                    className="block text-sm font-medium text-slate-800"
                  >
                    Contraseña actual
                  </label>
                  <input
                    id="currentPassword"
                    type="password"
                    autoComplete="current-password"
                    className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                    aria-invalid={passwordForm.formState.errors.currentPassword ? 'true' : 'false'}
                    {...passwordForm.register('currentPassword')}
                  />
                  {passwordForm.formState.errors.currentPassword ? (
                    <p role="alert" className="text-sm text-red-700">
                      {passwordForm.formState.errors.currentPassword.message}
                    </p>
                  ) : null}
                </div>

                <div className="space-y-1.5">
                  <label htmlFor="newPassword" className="block text-sm font-medium text-slate-800">
                    Nueva contraseña
                  </label>
                  <input
                    id="newPassword"
                    type="password"
                    autoComplete="new-password"
                    className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                    placeholder="Mínimo 8 caracteres"
                    aria-invalid={passwordForm.formState.errors.newPassword ? 'true' : 'false'}
                    {...passwordForm.register('newPassword')}
                  />
                  {passwordForm.formState.errors.newPassword ? (
                    <p role="alert" className="text-sm text-red-700">
                      {passwordForm.formState.errors.newPassword.message}
                    </p>
                  ) : null}
                </div>

                <div className="space-y-1.5">
                  <label
                    htmlFor="confirmNewPassword"
                    className="block text-sm font-medium text-slate-800"
                  >
                    Confirmar nueva contraseña
                  </label>
                  <input
                    id="confirmNewPassword"
                    type="password"
                    autoComplete="new-password"
                    className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                    placeholder="Repite tu nueva contraseña"
                    aria-invalid={
                      passwordForm.formState.errors.confirmNewPassword ? 'true' : 'false'
                    }
                    {...passwordForm.register('confirmNewPassword')}
                  />
                  {passwordForm.formState.errors.confirmNewPassword ? (
                    <p role="alert" className="text-sm text-red-700">
                      {passwordForm.formState.errors.confirmNewPassword.message}
                    </p>
                  ) : null}
                </div>

                <button
                  type="submit"
                  disabled={passwordForm.formState.isSubmitting}
                  className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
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
