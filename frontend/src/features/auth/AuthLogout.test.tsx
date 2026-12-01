import { QueryClient, QueryClientProvider, useQuery } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useNavigate } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState, getAccessToken } from '../../shared/api/httpClient';
import { clearAuthApiCache } from './authApi';
import { AuthProvider } from './AuthContext';
import { LoginPage } from './LoginPage';
import { ProfileMenu } from './ProfileMenu';
import { useAuth } from './useAuth';

function DashboardWithCacheStub() {
  const { user, isAuthenticated, isRestoring } = useAuth();
  const navigate = useNavigate();
  const cachedQuery = useQuery<{ secretNote: string }>({
    queryKey: ['private-summary'],
    queryFn: async () => ({ secretNote: 'Saldo privado de Ana' }),
    enabled: isAuthenticated,
  });

  if (isRestoring) {
    return <p>Restaurando sesión…</p>;
  }

  return (
    <div>
      <header>
        <ProfileMenu />
      </header>
      <main>
        {isAuthenticated && user ? (
          <div>
            <p>Bienvenida {user.name}</p>
            <p>{cachedQuery.data?.secretNote ?? 'Cargando dato privado'}</p>
          </div>
        ) : (
          <p>Vista sin sesión activa</p>
        )}
        <button type="button" onClick={() => navigate('/login')}>
          Ir a login
        </button>
      </main>
    </div>
  );
}

function LoginWithBackButton() {
  const navigate = useNavigate();
  return (
    <div>
      <LoginPage />
      <button type="button" onClick={() => navigate('/')}>
        Simular botón atrás
      </button>
    </div>
  );
}

function createTestQueryClient() {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });
}

function renderLogoutApp(queryClient: QueryClient) {
  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={['/']}>
          <Routes>
            <Route path="/" element={<DashboardWithCacheStub />} />
            <Route path="/login" element={<LoginWithBackButton />} />
            <Route path="/registro" element={<p>Pantalla de registro</p>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

describe('Cierre de sesión (HU-2.3)', () => {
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

  it('cierra sesión en el backend, limpia token y caché de TanStack Query y redirige a /login', async () => {
    const user = userEvent.setup();
    const queryClient = createTestQueryClient();
    const clearCacheSpy = vi.spyOn(queryClient, 'clear');
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo-ana' }), {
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
      if (url === '/api/v1/auth/logout') {
        return new Response(null, { status: 204 });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderLogoutApp(queryClient);

    expect(await screen.findByText('Bienvenida Ana Gómez')).toBeInTheDocument();
    expect(await screen.findByText('Saldo privado de Ana')).toBeInTheDocument();
    expect(queryClient.getQueryCache().getAll().length).toBeGreaterThan(0);
    expect(getAccessToken()).toBe('jwt-activo-ana');

    const menuButton = screen.getByRole('button', { name: 'Menú de perfil' });
    expect(menuButton).toHaveClass('min-h-11');
    await user.click(menuButton);

    const logoutButton = screen.getByRole('menuitem', { name: 'Cerrar sesión' });
    expect(logoutButton).toHaveClass('min-h-11');
    await user.click(logoutButton);

    expect(await screen.findByRole('heading', { name: 'Inicia sesión' })).toBeInTheDocument();
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/auth/logout',
      expect.objectContaining({ method: 'POST', credentials: 'same-origin' }),
    );
    expect(getAccessToken()).toBeNull();
    expect(clearCacheSpy).toHaveBeenCalledTimes(1);
    expect(queryClient.getQueryData(['private-summary'])).toBeUndefined();
    expect(
      queryClient.getQueryCache().getAll().every((query) => query.state.data === undefined),
    ).toBe(true);
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);

    // Simular regreso a la ruta previa: no quedan datos privados ni caché de Ana.
    await user.click(screen.getByRole('button', { name: 'Simular botón atrás' }));
    expect(await screen.findByText('Vista sin sesión activa')).toBeInTheDocument();
    expect(screen.queryByText('Bienvenida Ana Gómez')).not.toBeInTheDocument();
    expect(screen.queryByText('Saldo privado de Ana')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Menú de perfil' })).not.toBeInTheDocument();
  });

  it('limpia token, caché y redirige a /login incluso si /logout falla por red', async () => {
    const user = userEvent.setup();
    const queryClient = createTestQueryClient();
    const clearCacheSpy = vi.spyOn(queryClient, 'clear');
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo-carlos' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me') {
        return new Response(
          JSON.stringify({
            id: 2,
            name: 'Carlos Ruiz',
            email: 'carlos@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/auth/logout') {
        throw new TypeError('Failed to fetch');
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderLogoutApp(queryClient);

    expect(await screen.findByText('Bienvenida Carlos Ruiz')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Menú de perfil' }));
    await user.click(screen.getByRole('menuitem', { name: 'Cerrar sesión' }));

    expect(await screen.findByRole('heading', { name: 'Inicia sesión' })).toBeInTheDocument();
    await waitFor(() => {
      expect(getAccessToken()).toBeNull();
      expect(clearCacheSpy).toHaveBeenCalledTimes(1);
      expect(queryClient.getQueryData(['private-summary'])).toBeUndefined();
    });
  });

  it('cierra el menú de perfil al presionar Escape', async () => {
    const user = userEvent.setup();
    const queryClient = createTestQueryClient();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo-ana' }), {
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

    renderLogoutApp(queryClient);

    await user.click(await screen.findByRole('button', { name: 'Menú de perfil' }));
    expect(screen.getByRole('menuitem', { name: 'Cerrar sesión' })).toBeInTheDocument();

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('menuitem', { name: 'Cerrar sesión' })).not.toBeInTheDocument();
  });
});
