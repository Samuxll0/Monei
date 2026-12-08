import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { SettingsProvider } from '../settings/SettingsContext';
import { SettingsPage } from '../settings/SettingsPage';
import { TutorialPage } from './TutorialPage';

function renderOnboardingApp(initialEntry = '/') {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <SettingsProvider>
          <MemoryRouter initialEntries={[initialEntry]}>
            <Routes>
              <Route element={<RutaProtegida />}>
                <Route path="/" element={<h1>Inicio Monei</h1>} />
                <Route path="/configuracion" element={<SettingsPage />} />
                <Route path="/tutorial" element={<TutorialPage />} />
              </Route>
              <Route path="/login" element={<h1>Inicia sesión</h1>} />
            </Routes>
          </MemoryRouter>
        </SettingsProvider>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

describe('Tutorial inicial (HU-9.1)', () => {
  beforeEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    localStorage.clear();
    sessionStorage.clear();
  });

  afterEach(() => {
    cleanup();
    clearAuthSessionState();
    clearAuthApiCache();
    document.documentElement.classList.remove('dark');
    vi.restoreAllMocks();
  });

  it('se abre automáticamente al primer ingreso con 3 pasos sin WhatsApp ni navegación inferior', async () => {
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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: false,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderOnboardingApp('/');

    expect(await screen.findByText('Paso 1 de 3')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Bienvenido a Monei' })).toBeInTheDocument();
    expect(screen.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '1');
    expect(screen.getByRole('button', { name: 'Atrás' })).toBeDisabled();
    expect(screen.queryByRole('navigation', { name: 'Navegación principal' })).not.toBeInTheDocument();
    expect(document.body).not.toHaveTextContent(/WhatsApp/i);

    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    expect(screen.getByText('Paso 2 de 3')).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Registra tus movimientos en segundos' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Atrás' })).toBeEnabled();
    expect(document.body).not.toHaveTextContent(/WhatsApp/i);

    await user.click(screen.getByRole('button', { name: 'Atrás' }));
    expect(screen.getByText('Paso 1 de 3')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Bienvenido a Monei' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    expect(screen.getByText('Paso 3 de 3')).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Entiende tus finanzas en el inicio' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Empezar' })).toBeInTheDocument();
    expect(document.body).not.toHaveTextContent(/WhatsApp/i);
  });

  it('al interrumpir a la mitad sin completar vuelve a aparecer en el siguiente ingreso', async () => {
    const user = userEvent.setup();
    let patchCalls = 0;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo' }), {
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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: false,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        patchCalls += 1;
        return new Response('{}', { status: 200 });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    const firstMount = renderOnboardingApp('/');
    expect(await screen.findByText('Paso 1 de 3')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    expect(screen.getByText('Paso 2 de 3')).toBeInTheDocument();
    expect(patchCalls).toBe(0);

    // Simula cierre/interrupción en medio del tutorial y nuevo ingreso
    firstMount.unmount();
    clearAuthSessionState();
    clearAuthApiCache();

    renderOnboardingApp('/');
    expect(await screen.findByText('Paso 1 de 3')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Bienvenido a Monei' })).toBeInTheDocument();
    expect(patchCalls).toBe(0);
  });

  it('al completar con Empezar persiste tutorialCompleted en backend y no reaparece', async () => {
    const user = userEvent.setup();
    let tutorialCompleted = false;
    const patchPayloads: Array<Record<string, unknown>> = [];

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo' }), {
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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as { tutorialCompleted?: boolean };
        patchPayloads.push(body);
        if (typeof body.tutorialCompleted === 'boolean') {
          tutorialCompleted = body.tutorialCompleted;
        }
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    const firstMount = renderOnboardingApp('/');
    expect(await screen.findByText('Paso 1 de 3')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    await user.click(screen.getByRole('button', { name: 'Empezar' }));

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Inicio Monei' })).toBeInTheDocument();
    });
    expect(patchPayloads).toEqual([{ tutorialCompleted: true }]);
    expect(screen.getByRole('navigation', { name: 'Navegación principal' })).toBeInTheDocument();

    firstMount.unmount();
    clearAuthSessionState();
    clearAuthApiCache();

    renderOnboardingApp('/');
    expect(await screen.findByRole('heading', { name: 'Inicio Monei' })).toBeInTheDocument();
    expect(screen.queryByText('Paso 1 de 3')).not.toBeInTheDocument();
  });

  it('permite saltar desde el primer paso, muestra error si falla el guardado y reintenta', async () => {
    const user = userEvent.setup();
    let tutorialCompleted = false;
    let failFirstPatch = true;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo' }), {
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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        if (failFirstPatch) {
          failFirstPatch = false;
          return new Response(
            JSON.stringify({
              code: 'INTERNAL_ERROR',
              message: 'No pudimos guardar el tutorial ahora mismo.',
              details: [],
            }),
            { status: 500, headers: { 'Content-Type': 'application/json' } },
          );
        }
        tutorialCompleted = true;
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderOnboardingApp('/');
    expect(await screen.findByText('Paso 1 de 3')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Saltar' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('No pudimos guardar el tutorial ahora mismo.');

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Inicio Monei' })).toBeInTheDocument();
    });
    expect(tutorialCompleted).toBe(true);
  });

  it('permite repetir el tutorial desde Configuración sin cambiar tutorialCompleted', async () => {
    const user = userEvent.setup();
    let patchCalls = 0;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

      if (url === '/api/v1/auth/refresh') {
        return new Response(JSON.stringify({ accessToken: 'jwt-activo' }), {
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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts?includeArchived=true') {
        return new Response(
          JSON.stringify({
            accounts: [],
            summary: {
              totalBalance: 0,
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        patchCalls += 1;
        return new Response('{}', { status: 200 });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderOnboardingApp('/configuracion');

    const replayLink = await screen.findByRole('link', { name: 'Ver tutorial de nuevo' });
    await user.click(replayLink);

    expect(await screen.findByText('Paso 1 de 3')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Bienvenido a Monei' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    await user.click(screen.getByRole('button', { name: 'Siguiente' }));
    expect(screen.getByText('Paso 3 de 3')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Volver a configuración' }));
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Configuración' })).toBeInTheDocument();
    });
    expect(patchCalls).toBe(0);
  });
});
