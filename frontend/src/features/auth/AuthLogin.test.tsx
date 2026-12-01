import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { apiFetch, clearAuthSessionState, getAccessToken } from '../../shared/api/httpClient';
import { clearAuthApiCache } from './authApi';
import { AuthProvider } from './AuthContext';
import { LoginPage } from './LoginPage';
import { useAuth } from './useAuth';

function AuthenticatedHomeStub() {
  const { user, isAuthenticated, isRestoring } = useAuth();
  if (isRestoring) {
    return <p>Restaurando sesión…</p>;
  }
  return (
    <div>
      <p>Inicio</p>
      {isAuthenticated && user ? <p>Sesión activa: {user.name}</p> : <p>Sin sesión</p>}
    </div>
  );
}

function renderWithAuth(initialPath = '/login') {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialPath]}>
          <Routes>
            <Route path="/" element={<AuthenticatedHomeStub />} />
            <Route path="/login" element={<LoginPage />} />
            <Route path="/registro" element={<p>Pantalla de registro</p>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

describe('Inicio de sesión y sesión en memoria (HU-2.2)', () => {
  beforeEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    localStorage.clear();
    sessionStorage.clear();
  });

  afterEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    vi.restoreAllMocks();
  });

  it('muestra errores de validación en español y configura inputMode="email"', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    renderWithAuth('/login');

    const emailInput = screen.getByLabelText('Correo electrónico');
    expect(emailInput).toHaveAttribute('inputMode', 'email');

    await user.click(screen.getByRole('button', { name: 'Iniciar sesión' }));

    expect(await screen.findByText('Ingresa tu correo.')).toBeInTheDocument();
    expect(screen.getByText('Ingresa tu contraseña.')).toBeInTheDocument();
  });

  it('inicia sesión, guarda el access token solo en memoria y navega al inicio', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/auth/login') {
        return new Response(JSON.stringify({ accessToken: 'jwt-en-memoria-123' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me') {
        return new Response(
          JSON.stringify({
            id: 10,
            name: 'Ana Gómez',
            email: 'ana@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderWithAuth('/login');

    await user.type(screen.getByLabelText('Correo electrónico'), 'ana@mail.com');
    await user.type(screen.getByLabelText('Contraseña'), 'ClaveSegura123');
    await user.click(screen.getByRole('button', { name: 'Iniciar sesión' }));

    expect(await screen.findByText('Sesión activa: Ana Gómez')).toBeInTheDocument();
    expect(getAccessToken()).toBe('jwt-en-memoria-123');
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
  });

  it('muestra error genérico en español ante 401', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/auth/login') {
        return new Response(
          JSON.stringify({
            code: 'INVALID_CREDENTIALS',
            message: 'Correo o contraseña incorrectos.',
            details: [],
          }),
          { status: 401, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderWithAuth('/login');

    await user.type(screen.getByLabelText('Correo electrónico'), 'ana@mail.com');
    await user.type(screen.getByLabelText('Contraseña'), 'ClaveIncorrecta');
    await user.click(screen.getByRole('button', { name: 'Iniciar sesión' }));

    expect(await screen.findByText('Correo o contraseña incorrectos.')).toBeInTheDocument();
  });

  it('muestra aviso y botón Reenviar correo cuando la cuenta está pendiente de verificación (403)', async () => {
    const user = userEvent.setup();
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
          status: 401,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/auth/login') {
        return new Response(
          JSON.stringify({
            code: 'EMAIL_NOT_VERIFIED',
            message: 'Debes verificar tu correo antes de iniciar sesión.',
            details: [],
          }),
          { status: 403, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/auth/resend-verification') {
        return new Response(
          JSON.stringify({
            message: 'Si el correo está registrado y pendiente de verificación, enviamos un nuevo enlace.',
          }),
          { status: 202, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderWithAuth('/login');

    await user.type(screen.getByLabelText('Correo electrónico'), 'pendiente@mail.com');
    await user.type(screen.getByLabelText('Contraseña'), 'ClaveSegura123');
    await user.click(screen.getByRole('button', { name: 'Iniciar sesión' }));

    expect(await screen.findByText('Tu cuenta aún no está verificada.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Reenviar correo' }));

    expect(
      await screen.findByText(
        'Si el correo está registrado y pendiente de verificación, enviamos un nuevo enlace.',
      ),
    ).toBeInTheDocument();
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/auth/resend-verification',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({ email: 'pendiente@mail.com' }),
      }),
    );
  });

  it('restaura sesión al montar usando /auth/refresh y /users/me sin usar localStorage', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-restaurado' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me') {
        return new Response(
          JSON.stringify({
            id: 22,
            name: 'Carlos Ruiz',
            email: 'carlos@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderWithAuth('/');

    expect(await screen.findByText('Sesión activa: Carlos Ruiz')).toBeInTheDocument();
    expect(getAccessToken()).toBe('jwt-restaurado');
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
  });

  it('renueva el access token automáticamente tras 401 y reintenta la petición original una sola vez', async () => {
    let meCalls = 0;
    let refreshCalls = 0;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const authHeader =
        init?.headers instanceof Headers
          ? init.headers.get('Authorization')
          : (init?.headers as Record<string, string> | undefined)?.Authorization;

      if (url === '/api/v1/auth/refresh') {
        refreshCalls += 1;
        return new Response(JSON.stringify({ accessToken: `jwt-rotado-${refreshCalls}` }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me') {
        meCalls += 1;
        if (meCalls === 1) {
          return new Response(
            JSON.stringify({
              id: 22,
              name: 'Carlos Ruiz',
              email: 'carlos@mail.com',
              status: 'ACTIVE',
            }),
            { status: 200, headers: { 'Content-Type': 'application/json' } },
          );
        }
        // Primera llamada protegida tras caducar token -> 401; luego reintenta con jwt-rotado-2.
        if (authHeader === 'Bearer jwt-rotado-1') {
          return new Response(JSON.stringify({ code: 'UNAUTHORIZED', message: 'Token expirado' }), {
            status: 401,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        expect(authHeader).toBe('Bearer jwt-rotado-2');
        return new Response(
          JSON.stringify({
            id: 22,
            name: 'Carlos Ruiz',
            email: 'carlos@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderWithAuth('/');
    expect(await screen.findByText('Sesión activa: Carlos Ruiz')).toBeInTheDocument();
    expect(getAccessToken()).toBe('jwt-rotado-1');

    const refreshedProfile = await apiFetch<{ email: string }>('/api/v1/users/me');

    expect(refreshedProfile.email).toBe('carlos@mail.com');
    await waitFor(() => {
      expect(refreshCalls).toBe(2);
      expect(getAccessToken()).toBe('jwt-rotado-2');
    });
  });
});
