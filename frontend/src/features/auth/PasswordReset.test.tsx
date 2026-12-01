import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from './authApi';
import { AuthProvider } from './AuthContext';
import { ForgotPasswordPage } from './ForgotPasswordPage';
import { LoginPage } from './LoginPage';
import { ResetPasswordPage } from './ResetPasswordPage';

function renderResetRoutes(initialEntry: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/recuperar" element={<ForgotPasswordPage />} />
            <Route path="/restablecer" element={<ResetPasswordPage />} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

describe('Recuperación de contraseña (HU-2.5)', () => {
  beforeEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected unmocked fetch: ${url}`);
    });
  });

  afterEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    vi.restoreAllMocks();
  });

  it('muestra enlace a /recuperar en la pantalla de inicio de sesión', () => {
    renderResetRoutes('/login');
    expect(screen.getByRole('link', { name: '¿Olvidaste tu contraseña?' })).toHaveAttribute(
      'href',
      '/recuperar',
    );
  });

  it('valida correo en /recuperar y muestra confirmación genérica tras enviar', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/auth/forgot-password') {
        return new Response(
          JSON.stringify({
            message: 'Si el correo está registrado, enviamos un enlace para restablecer tu contraseña.',
          }),
          { status: 202, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderResetRoutes('/recuperar');

    const emailInput = screen.getByLabelText('Correo electrónico');
    expect(emailInput).toHaveAttribute('inputMode', 'email');

    await user.click(screen.getByRole('button', { name: 'Enviar enlace' }));
    expect(await screen.findByText('Ingresa tu correo.')).toBeInTheDocument();

    await user.type(emailInput, 'ana@mail.com');
    await user.click(screen.getByRole('button', { name: 'Enviar enlace' }));

    expect(
      await screen.findByText(
        'Si el correo está registrado, enviamos un enlace para restablecer tu contraseña.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByText(/spam/i)).toBeInTheDocument();
  });

  it('muestra enlace incompleto cuando falta el parámetro token en /restablecer', () => {
    renderResetRoutes('/restablecer');

    expect(
      screen.getByText('El enlace de recuperación está incompleto o no es válido.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Pedir otro enlace' })).toHaveAttribute(
      'href',
      '/recuperar',
    );
  });

  it('valida la nueva contraseña y permite restablecerla mostrando enlace a /login', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/auth/reset-password') {
        return new Response(
          JSON.stringify({
            message: 'Contraseña actualizada. Ya puedes iniciar sesión con tu nueva contraseña.',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderResetRoutes('/restablecer?token=token-valido');

    await user.type(screen.getByLabelText('Nueva contraseña'), 'corta');
    await user.click(screen.getByRole('button', { name: 'Guardar nueva contraseña' }));
    expect(
      await screen.findByText('La contraseña debe tener al menos 8 caracteres.'),
    ).toBeInTheDocument();

    await user.clear(screen.getByLabelText('Nueva contraseña'));
    await user.type(screen.getByLabelText('Nueva contraseña'), 'ClaveNueva123');
    await user.type(screen.getByLabelText('Confirmar nueva contraseña'), 'OtraClave456');
    await user.click(screen.getByRole('button', { name: 'Guardar nueva contraseña' }));
    expect(await screen.findByText('Las contraseñas no coinciden.')).toBeInTheDocument();

    await user.clear(screen.getByLabelText('Confirmar nueva contraseña'));
    await user.type(screen.getByLabelText('Confirmar nueva contraseña'), 'ClaveNueva123');
    await user.click(screen.getByRole('button', { name: 'Guardar nueva contraseña' }));

    expect(
      await screen.findByText(
        'Contraseña actualizada. Ya puedes iniciar sesión con tu nueva contraseña.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Iniciar sesión' })).toHaveAttribute('href', '/login');
  });

  it('muestra error claro y botón para pedir otro enlace cuando el token venció o ya se usó', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/auth/reset-password') {
        return new Response(
          JSON.stringify({
            code: 'RESET_TOKEN_INVALID',
            message: 'El enlace de recuperación venció. Solicita uno nuevo.',
            details: [],
          }),
          { status: 400, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderResetRoutes('/restablecer?token=vencido');

    await user.type(screen.getByLabelText('Nueva contraseña'), 'ClaveNueva123');
    await user.type(screen.getByLabelText('Confirmar nueva contraseña'), 'ClaveNueva123');
    await user.click(screen.getByRole('button', { name: 'Guardar nueva contraseña' }));

    expect(
      await screen.findByText('El enlace de recuperación venció. Solicita uno nuevo.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Pedir otro enlace' })).toHaveAttribute(
      'href',
      '/recuperar',
    );
  });
});
