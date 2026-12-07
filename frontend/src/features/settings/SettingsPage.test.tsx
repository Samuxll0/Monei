import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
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

function SettingsWithLiveMoney() {
  return (
    <div>
      <section aria-label="Monto en vivo de ejemplo">
        <MoneyText amount={25000} type="BALANCE" />
      </section>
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
    clearAuthSessionState();
    clearAuthApiCache();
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
});
