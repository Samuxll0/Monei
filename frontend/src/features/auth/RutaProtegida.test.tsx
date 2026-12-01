import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from './authApi';
import { AuthProvider } from './AuthContext';
import { LoginPage } from './LoginPage';
import { RutaProtegida } from './RutaProtegida';

function renderProtectedRouter(initialEntry: string | { pathname: string; state?: unknown }) {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route path="/" element={<h1>Inicio privado</h1>} />
              <Route path="/cuentas" element={<h1>Mis cuentas activas</h1>} />
            </Route>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/registro" element={<h1>Crea tu cuenta</h1>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

describe('RutaProtegida (HU-2.4)', () => {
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

  it('muestra pantalla de carga mientras restaura sesión sin exponer datos ni redirigir antes de tiempo', async () => {
    let resolveRefresh!: (value: Response) => void;
    const pendingRefresh = new Promise<Response>((resolve) => {
      resolveRefresh = resolve;
    });

    vi.spyOn(globalThis, 'fetch').mockReturnValueOnce(pendingRefresh);

    renderProtectedRouter('/cuentas');

    expect(screen.getByText('Verificando tu sesión…')).toBeInTheDocument();
    expect(screen.queryByText('Mis cuentas activas')).not.toBeInTheDocument();

    resolveRefresh(
      new Response(JSON.stringify({ code: 'INVALID_REFRESH_TOKEN', message: 'Sin sesión' }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    expect(await screen.findByRole('heading', { name: 'Inicia sesión' })).toBeInTheDocument();
  });

  it('redirige a /login sin sesión y regresa a la ruta original al iniciar sesión', async () => {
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
        return new Response(JSON.stringify({ accessToken: 'jwt-valido' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me') {
        return new Response(
          JSON.stringify({
            id: 1,
            name: 'Ana Gómez',
            email: 'ana@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderProtectedRouter('/cuentas?tab=activas');

    expect(await screen.findByRole('heading', { name: 'Inicia sesión' })).toBeInTheDocument();
    expect(screen.queryByText('Mis cuentas activas')).not.toBeInTheDocument();

    await user.type(screen.getByLabelText('Correo electrónico'), 'ana@mail.com');
    await user.type(screen.getByLabelText('Contraseña'), 'ClaveSegura123');
    await user.click(screen.getByRole('button', { name: 'Iniciar sesión' }));

    expect(await screen.findByRole('heading', { name: 'Mis cuentas activas' })).toBeInTheDocument();
  });

  it('bloquea redirecciones externas en state.from y envía al inicio interno tras iniciar sesión', async () => {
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
        return new Response(JSON.stringify({ accessToken: 'jwt-valido' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me') {
        return new Response(
          JSON.stringify({
            id: 1,
            name: 'Ana Gómez',
            email: 'ana@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderProtectedRouter({ pathname: '/login', state: { from: 'https://evil.example/phish' } });

    await user.type(screen.getByLabelText('Correo electrónico'), 'ana@mail.com');
    await user.type(screen.getByLabelText('Contraseña'), 'ClaveSegura123');
    await user.click(screen.getByRole('button', { name: 'Iniciar sesión' }));

    expect(await screen.findByRole('heading', { name: 'Inicio privado' })).toBeInTheDocument();
  });

  it('permite el acceso directo a la ruta privada cuando la sesión se restaura correctamente', async () => {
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
            id: 1,
            name: 'Ana Gómez',
            email: 'ana@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderProtectedRouter('/cuentas');

    expect(await screen.findByRole('heading', { name: 'Mis cuentas activas' })).toBeInTheDocument();
  });
});
