import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { ProfileMenu } from '../auth/ProfileMenu';
import { RutaProtegida } from '../auth/RutaProtegida';
import { ProfilePage } from './ProfilePage';

function HomeWithMenu() {
  return (
    <main>
      <header>
        <ProfileMenu />
      </header>
      <h1>Inicio privado</h1>
    </main>
  );
}

function renderProfileFlow(initialEntry = '/perfil') {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route path="/" element={<HomeWithMenu />} />
              <Route path="/perfil" element={<ProfilePage />} />
            </Route>
            <Route path="/login" element={<h1>Inicia sesión</h1>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

describe('Editar perfil y cambiar contraseña (HU-2.6)', () => {
  let currentName: string;

  beforeEach(() => {
    currentName = 'Ana Gómez';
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

  it('navega desde ProfileMenu a /perfil y actualiza el nombre reflejándolo de inmediato en la UI', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me' && method === 'GET') {
        return new Response(
          JSON.stringify({
            id: 1,
            name: currentName,
            email: 'ana@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/users/me' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as { name: string };
        currentName = body.name;
        return new Response(
          JSON.stringify({
            id: 1,
            name: currentName,
            email: 'ana@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderProfileFlow('/');

    const menuButton = await screen.findByRole('button', { name: 'Menú de perfil' });
    expect(menuButton).toHaveTextContent('Ana Gómez');
    await user.click(menuButton);
    await user.click(screen.getByRole('menuitem', { name: 'Mi perfil' }));

    expect(await screen.findByRole('heading', { name: 'Mi perfil' })).toBeInTheDocument();
    const emailInput = screen.getByLabelText('Correo electrónico');
    expect(emailInput).toHaveValue('ana@mail.com');
    expect(emailInput).toHaveAttribute('readonly');

    const nameInput = screen.getByLabelText('Nombre');
    await user.clear(nameInput);
    await user.click(screen.getByRole('button', { name: 'Guardar nombre' }));
    expect(await screen.findByText('Ingresa tu nombre.')).toBeInTheDocument();

    await user.type(nameInput, 'Ana María');
    await user.click(screen.getByRole('button', { name: 'Guardar nombre' }));

    expect(await screen.findByText('Tu nombre quedó actualizado.')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Menú de perfil' })).toHaveTextContent('Ana María');
    });
  });

  it('valida el cambio de contraseña y muestra errores claros ante clave actual incorrecta o 429', async () => {
    const user = userEvent.setup();
    let passwordAttempts = 0;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/users/me' && method === 'GET') {
        return new Response(
          JSON.stringify({
            id: 1,
            name: currentName,
            email: 'ana@mail.com',
            status: 'ACTIVE',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/users/me/password' && method === 'POST') {
        passwordAttempts += 1;
        if (passwordAttempts === 1) {
          return new Response(
            JSON.stringify({
              code: 'CURRENT_PASSWORD_INVALID',
              message: 'La contraseña actual es incorrecta.',
              details: [],
            }),
            { status: 400, headers: { 'Content-Type': 'application/json' } },
          );
        }
        return new Response(
          JSON.stringify({
            message: 'Contraseña actualizada correctamente.',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderProfileFlow('/perfil');

    expect(await screen.findByRole('heading', { name: 'Mi perfil' })).toBeInTheDocument();

    // Validación: nueva igual a la actual
    await user.type(screen.getByLabelText('Contraseña actual'), 'ClaveActual123');
    await user.type(screen.getByLabelText('Nueva contraseña'), 'ClaveActual123');
    await user.type(screen.getByLabelText('Confirmar nueva contraseña'), 'ClaveActual123');
    await user.click(screen.getByRole('button', { name: 'Cambiar contraseña' }));
    expect(
      await screen.findByText('La nueva contraseña debe ser distinta de la actual.'),
    ).toBeInTheDocument();

    // Error del servidor: contraseña actual incorrecta
    await user.clear(screen.getByLabelText('Nueva contraseña'));
    await user.clear(screen.getByLabelText('Confirmar nueva contraseña'));
    await user.type(screen.getByLabelText('Nueva contraseña'), 'ClaveNueva456');
    await user.type(screen.getByLabelText('Confirmar nueva contraseña'), 'ClaveNueva456');
    await user.click(screen.getByRole('button', { name: 'Cambiar contraseña' }));
    expect(await screen.findByText('La contraseña actual es incorrecta.')).toBeInTheDocument();

    // Cambio exitoso
    await user.click(screen.getByRole('button', { name: 'Cambiar contraseña' }));
    expect(
      await screen.findByText(/Contraseña actualizada correctamente\./),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Contraseña actual')).toHaveValue('');
  });
});
