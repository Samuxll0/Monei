import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { MoneyText } from '../../shared/money/MoneyText';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { SettingsProvider } from './SettingsContext';
import { SettingsPage } from './SettingsPage';
import { useSettings } from './useSettings';

function LiveDatePreview() {
  const { formatDate } = useSettings();
  return (
    <section aria-label="Fecha en vivo de ejemplo">
      <span>{formatDate('2026-12-05')}</span>
    </section>
  );
}

function SettingsWithLiveMoney() {
  return (
    <div>
      <section aria-label="Monto en vivo de ejemplo">
        <MoneyText amount={25000} type="BALANCE" />
      </section>
      <LiveDatePreview />
      <SettingsPage />
    </div>
  );
}

function renderSettingsFlow(initialEntry = '/configuracion') {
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
                <Route path="/configuracion" element={<SettingsWithLiveMoney />} />
              </Route>
              <Route path="/login" element={<h1>Inicia sesión</h1>} />
            </Routes>
          </MemoryRouter>
        </SettingsProvider>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

describe('Configuración · Moneda por defecto (HU-8.1)', () => {
  let currentCurrency: 'COP' | 'USD' | 'EUR';

  beforeEach(() => {
    currentCurrency = 'COP';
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

  it('muestra COP por defecto, vista previa formateada y el aviso de que no convierte montos existentes', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();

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
      if (url === '/api/v1/settings') {
        return new Response(
          JSON.stringify({
            mainCurrency: currentCurrency,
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
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderSettingsFlow();

    const copRadio = await screen.findByRole('radio', { name: /Peso colombiano \(COP\)/i });
    expect(copRadio).toHaveAttribute('aria-checked', 'true');
    expect(screen.getByText('Vista previa en COP')).toBeInTheDocument();
    expect(screen.getByRole('note')).toHaveTextContent(/No convierte/i);
    expect(
      screen.getByText(/Tu primera cuenta usará/i),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Guardar moneda' })).toBeDisabled();
  });

  it('cambia la moneda a USD y actualiza en vivo el formato de MoneyText alimentado por el contexto', async () => {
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
            mainCurrency: currentCurrency,
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as { mainCurrency: 'COP' | 'USD' | 'EUR' };
        currentCurrency = body.mainCurrency;
        return new Response(
          JSON.stringify({
            mainCurrency: currentCurrency,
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
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderSettingsFlow();

    const liveContainer = await screen.findByLabelText('Monto en vivo de ejemplo');
    await waitFor(() => {
      expect(liveContainer).toHaveTextContent(/25\.000$/);
    });

    const usdRadio = screen.getByRole('radio', { name: /Dólar estadounidense \(USD\)/i });
    await user.click(usdRadio);
    expect(usdRadio).toHaveAttribute('aria-checked', 'true');

    const saveButton = screen.getByRole('button', { name: 'Guardar moneda' });
    expect(saveButton).toBeEnabled();
    await user.click(saveButton);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent(
        /Tu moneda principal ahora es USD\. Los montos existentes no se convirtieron\./i,
      );
    });

    await waitFor(() => {
      expect(liveContainer).toHaveTextContent(/25\.000,00/);
    });
  });

  it('muestra aviso reforzado cuando el usuario tiene cuentas existentes en otra moneda', async () => {
    const user = userEvent.setup();

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();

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
      if (url === '/api/v1/settings') {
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
            accounts: [
              {
                id: 10,
                name: 'Efectivo',
                type: 'CASH',
                currency: 'COP',
                initialBalance: 100000,
                balance: 100000,
                archived: false,
                isDefault: true,
                hasTransactions: false,
                createdAt: '2026-12-01T10:00:00Z',
              },
            ],
            summary: {
              totalBalance: 100000,
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderSettingsFlow();

    const eurRadio = await screen.findByRole('radio', { name: /Euro \(EUR\)/i });
    await user.click(eurRadio);

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(
      /Tienes 1 cuenta en otra moneda\. Sus saldos existentes no se convertirán automáticamente/i,
    );
  });

  it('muestra estados de carga y error y permite reintentar', async () => {
    const user = userEvent.setup();
    let failFirstSettingsGet = true;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();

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
      if (url === '/api/v1/settings') {
        if (failFirstSettingsGet) {
          failFirstSettingsGet = false;
          return new Response(
            JSON.stringify({
              code: 'INTERNAL_ERROR',
              message: 'Error temporal cargando configuración.',
              details: [],
            }),
            { status: 500, headers: { 'Content-Type': 'application/json' } },
          );
        }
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
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderSettingsFlow();

    expect(await screen.findByText('Cargando tu configuración…')).toBeInTheDocument();

    expect(
      await screen.findByText('No pudimos cargar tu configuración'),
    ).toBeInTheDocument();
    expect(screen.getByText('Error temporal cargando configuración.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    expect(
      await screen.findByRole('radio', { name: /Peso colombiano \(COP\)/i }),
    ).toBeInTheDocument();
  });

  it('cambia el formato de fecha y el día de inicio del mes actualizando la UI en vivo (HU-8.2)', async () => {
    const user = userEvent.setup();
    let currentDateFormat: 'DD/MM/YYYY' | 'MM/DD/YYYY' | 'YYYY-MM-DD' = 'DD/MM/YYYY';
    let currentMonthStartDay = 1;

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
            dateFormat: currentDateFormat,
            monthStartDay: currentMonthStartDay,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as {
          dateFormat?: 'DD/MM/YYYY' | 'MM/DD/YYYY' | 'YYYY-MM-DD';
          monthStartDay?: number;
        };
        if (body.dateFormat) {
          currentDateFormat = body.dateFormat;
        }
        if (typeof body.monthStartDay === 'number') {
          currentMonthStartDay = body.monthStartDay;
        }
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: currentDateFormat,
            monthStartDay: currentMonthStartDay,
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
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderSettingsFlow();

    const mmDdRadio = await screen.findByRole('radio', { name: /Mes \/ Día \/ Año/i });
    const liveDateContainer = screen.getByLabelText('Fecha en vivo de ejemplo');
    expect(liveDateContainer).toHaveTextContent('05/12/2026');
    await user.click(mmDdRadio);
    await user.click(screen.getByRole('button', { name: 'Guardar formato de fecha' }));

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent(
        /Tu formato de fecha ahora es MM\/DD\/YYYY\./i,
      );
    });
    expect(liveDateContainer).toHaveTextContent('12/05/2026');

    const monthStartSelect = screen.getByLabelText('Día del mes en que empieza tu período');
    await user.selectOptions(monthStartSelect, '15');
    expect(screen.getByText('Período actual con día 15')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Guardar día de inicio' }));
    await waitFor(() => {
      expect(
        screen.getByText(/Tu mes financiero ahora empieza el día 15\./i),
      ).toBeInTheDocument();
    });
  });

  it('cambia entre tema claro, oscuro y automático actualizando la clase del documento y monei-theme (HU-8.3)', async () => {
    const user = userEvent.setup();
    let currentTheme: 'LIGHT' | 'DARK' | 'SYSTEM' = 'SYSTEM';
    let systemDark = true;
    const listeners = new Set<(event: MediaQueryListEvent) => void>();

    Object.defineProperty(window, 'matchMedia', {
      writable: true,
      configurable: true,
      value: vi.fn().mockImplementation((query: string) => ({
        matches: systemDark,
        media: query,
        onchange: null,
        addEventListener: (_: string, listener: (event: MediaQueryListEvent) => void) => {
          listeners.add(listener);
        },
        removeEventListener: (_: string, listener: (event: MediaQueryListEvent) => void) => {
          listeners.delete(listener);
        },
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    });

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
            theme: currentTheme,
            onboardingCompleted: false,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as { theme?: 'LIGHT' | 'DARK' | 'SYSTEM' };
        if (body.theme) {
          currentTheme = body.theme;
        }
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: currentTheme,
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
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderSettingsFlow();

    const systemRadio = await screen.findByRole('radio', { name: /Automático \(sistema\)/i });
    expect(systemRadio).toHaveAttribute('aria-checked', 'true');
    expect(document.documentElement.classList.contains('dark')).toBe(true);

    const lightRadio = screen.getByRole('radio', { name: /^Claro/i });
    await user.click(lightRadio);
    expect(document.documentElement.classList.contains('dark')).toBe(false);

    await user.click(screen.getByRole('button', { name: 'Guardar tema' }));
    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent(/Tu tema visual ahora es Claro\./i);
    });
    expect(localStorage.getItem('monei-theme')).toBe('LIGHT');
    expect(Object.keys(localStorage)).toEqual(['monei-theme']);

    const darkRadio = screen.getByRole('radio', { name: /^Oscuro/i });
    await user.click(darkRadio);
    expect(document.documentElement.classList.contains('dark')).toBe(true);

    await user.click(screen.getByRole('button', { name: 'Guardar tema' }));
    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent(/Tu tema visual ahora es Oscuro\./i);
    });
    expect(localStorage.getItem('monei-theme')).toBe('DARK');

    systemDark = false;
    await user.click(systemRadio);
    await user.click(screen.getByRole('button', { name: 'Guardar tema' }));
    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent(
        /Tu tema visual ahora es Automático \(sistema\)\./i,
      );
    });
    expect(document.documentElement.classList.contains('dark')).toBe(false);
    expect(localStorage.getItem('monei-theme')).toBe('SYSTEM');

    // Simula cambio del sistema operativo en modo automático
    systemDark = true;
    for (const listener of listeners) {
      listener({ matches: true } as MediaQueryListEvent);
    }
    expect(document.documentElement.classList.contains('dark')).toBe(true);
    document.documentElement.classList.remove('dark');
  });

  it('muestra la opción para volver a ver el tutorial desde configuración (HU-9.1)', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();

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
      if (url === '/api/v1/settings') {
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
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderSettingsFlow();

    const replayLink = await screen.findByRole('link', { name: 'Ver tutorial de nuevo' });
    expect(replayLink).toHaveAttribute('href', '/tutorial?modo=repetir');
  });
});
