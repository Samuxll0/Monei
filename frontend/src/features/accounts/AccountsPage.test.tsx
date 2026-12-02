import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { AccountsPage } from './AccountsPage';

function renderAccountsPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={['/cuentas']}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route path="/cuentas" element={<AccountsPage />} />
            </Route>
            <Route path="/login" element={<h1>Inicia sesión</h1>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

function mockAuthenticatedUserFetch(
  customHandler?: (url: string, init?: RequestInit) => Promise<Response> | Response,
) {
  return vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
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
    if (customHandler) {
      return customHandler(url, init);
    }
    throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
  });
}

describe('Crear cuenta (HU-3.1)', () => {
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

  it('muestra estado vacío, abre el formulario con los 4 tipos, inputMode decimal y sin selector de moneda', async () => {
    const user = userEvent.setup();
    mockAuthenticatedUserFetch();

    renderAccountsPage();

    expect(
      await screen.findByText('Crea tu primera cuenta para empezar'),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Crear primera cuenta' }));

    expect(screen.getByRole('button', { name: /Efectivo/i })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    expect(screen.getByRole('button', { name: /Banco/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Billetera digital/i })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Tarjeta/i })).toBeInTheDocument();

    const balanceInput = screen.getByLabelText('Saldo inicial (COP)');
    expect(balanceInput).toHaveAttribute('inputmode', 'decimal');
    expect(screen.queryByLabelText(/Moneda/i)).not.toBeInTheDocument();
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
  });

  it('valida nombre obligatorio, solo espacios, >50 caracteres y formato/reglas de saldo inicial', async () => {
    const user = userEvent.setup();
    const fetchSpy = mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/accounts' && init?.method === 'POST') {
        const body = JSON.parse(String(init.body)) as {
          name: string;
          type: string;
          initialBalance: string;
        };
        return new Response(
          JSON.stringify({
            id: 10,
            name: body.name,
            type: body.type,
            currency: 'COP',
            initialBalance: Number(body.initialBalance),
            archived: false,
            isDefault: true,
            createdAt: '2026-12-02T00:00:00Z',
            updatedAt: '2026-12-02T00:00:00Z',
          }),
          { status: 201, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAccountsPage();
    await user.click(await screen.findByRole('button', { name: 'Nueva cuenta' }));

    const nameInput = screen.getByLabelText('Nombre de la cuenta');
    const balanceInput = screen.getByLabelText('Saldo inicial (COP)');
    const submitButton = screen.getByRole('button', { name: 'Guardar cuenta' });

    // Nombre vacío
    await user.click(submitButton);
    expect(await screen.findByText('Ingresa un nombre para la cuenta.')).toBeInTheDocument();

    // Solo espacios
    await user.type(nameInput, '   ');
    await user.click(submitButton);
    expect(await screen.findByText('Ingresa un nombre para la cuenta.')).toBeInTheDocument();

    // Más de 50 caracteres
    await user.clear(nameInput);
    await user.type(nameInput, 'a'.repeat(51));
    await user.click(submitButton);
    expect(
      await screen.findByText('El nombre no puede superar los 50 caracteres.'),
    ).toBeInTheDocument();

    // Letras y notación científica en saldo
    await user.clear(nameInput);
    await user.type(nameInput, 'Mi Tarjeta');
    await user.type(balanceInput, 'abc');
    await user.click(submitButton);
    expect(
      await screen.findByText(/Ingresa un monto válido con máximo dos decimales/i),
    ).toBeInTheDocument();

    await user.clear(balanceInput);
    await user.type(balanceInput, '1e5');
    await user.click(submitButton);
    expect(
      await screen.findByText(/Ingresa un monto válido con máximo dos decimales/i),
    ).toBeInTheDocument();

    // Más de dos decimales
    await user.clear(balanceInput);
    await user.type(balanceInput, '100.123');
    await user.click(submitButton);
    expect(
      await screen.findByText(/Ingresa un monto válido con máximo dos decimales/i),
    ).toBeInTheDocument();

    // Negativo en cuenta no-tarjeta
    await user.clear(balanceInput);
    await user.type(balanceInput, '-5000');
    await user.click(submitButton);
    expect(
      await screen.findByText('Solo las cuentas de tipo tarjeta permiten saldo inicial negativo.'),
    ).toBeInTheDocument();

    // Ninguna petición POST enviada hasta aquí
    expect(
      fetchSpy.mock.calls.filter(([reqUrl]) => reqUrl === '/api/v1/accounts'),
    ).toHaveLength(0);

    // Negativo válido al cambiar a Tarjeta
    await user.click(screen.getByRole('button', { name: /Tarjeta/i }));
    await user.click(submitButton);

    expect(await screen.findByText('Cuenta «Mi Tarjeta» creada correctamente.')).toBeInTheDocument();
    expect(screen.getByText('Mi Tarjeta')).toBeInTheDocument();
    expect(screen.getByText('Predeterminada')).toBeInTheDocument();
  });

  it('muestra estado de carga, agrega la cuenta a la lista y marca solo la primera como predeterminada', async () => {
    const user = userEvent.setup();
    let resolveCreate!: (value: Response) => void;
    let callCount = 0;

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/accounts' && init?.method === 'POST') {
        callCount += 1;
        if (callCount === 1) {
          return new Promise<Response>((resolve) => {
            resolveCreate = resolve;
          });
        }
        return new Response(
          JSON.stringify({
            id: 2,
            name: 'Nequi',
            type: 'DIGITAL_WALLET',
            currency: 'COP',
            initialBalance: 80000,
            archived: false,
            isDefault: false,
            createdAt: '2026-12-02T00:01:00Z',
            updatedAt: '2026-12-02T00:01:00Z',
          }),
          { status: 201, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAccountsPage();
    await user.click(await screen.findByRole('button', { name: 'Nueva cuenta' }));

    await user.type(screen.getByLabelText('Nombre de la cuenta'), 'Efectivo');
    await user.type(screen.getByLabelText('Saldo inicial (COP)'), '50000.50');
    await user.click(screen.getByRole('button', { name: 'Guardar cuenta' }));

    const loadingButton = await screen.findByRole('button', { name: 'Guardando…' });
    expect(loadingButton).toBeDisabled();

    resolveCreate(
      new Response(
        JSON.stringify({
          id: 1,
          name: 'Efectivo',
          type: 'CASH',
          currency: 'COP',
          initialBalance: 50000.5,
          archived: false,
          isDefault: true,
          createdAt: '2026-12-02T00:00:00Z',
          updatedAt: '2026-12-02T00:00:00Z',
        }),
        { status: 201, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    expect(
      await screen.findByText('Cuenta «Efectivo» creada correctamente.'),
    ).toBeInTheDocument();
    expect(screen.getByText('Efectivo')).toBeInTheDocument();
    expect(screen.getByText('Predeterminada')).toBeInTheDocument();
    expect(screen.getByText(/50\.000,50/)).toBeInTheDocument();

    // Segunda cuenta no queda predeterminada
    await user.click(screen.getByRole('button', { name: 'Nueva cuenta' }));
    await user.type(screen.getByLabelText('Nombre de la cuenta'), 'Nequi');
    await user.click(screen.getByRole('button', { name: /Billetera digital/i }));
    await user.type(screen.getByLabelText('Saldo inicial (COP)'), '80000');
    await user.click(screen.getByRole('button', { name: 'Guardar cuenta' }));

    expect(await screen.findByText('Nequi')).toBeInTheDocument();
    expect(screen.getAllByText('Predeterminada')).toHaveLength(1);
    expect(screen.getByText('2 cuentas creadas')).toBeInTheDocument();
  });

  it('muestra errores claros ante nombre duplicado (409) y fallo de red', async () => {
    const user = userEvent.setup();
    let attempt = 0;

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/accounts' && init?.method === 'POST') {
        attempt += 1;
        if (attempt === 1) {
          return new Response(
            JSON.stringify({
              code: 'ACCOUNT_NAME_ALREADY_EXISTS',
              message: 'Ya tienes una cuenta activa con ese nombre. Elige otro nombre.',
              details: [],
            }),
            { status: 409, headers: { 'Content-Type': 'application/json' } },
          );
        }
        throw new TypeError('Failed to fetch');
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAccountsPage();
    await user.click(await screen.findByRole('button', { name: 'Nueva cuenta' }));

    await user.type(screen.getByLabelText('Nombre de la cuenta'), 'Efectivo');
    await user.click(screen.getByRole('button', { name: 'Guardar cuenta' }));

    expect(
      await screen.findByText('Ya tienes una cuenta activa con ese nombre. Elige otro nombre.'),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Guardar cuenta' }));
    await waitFor(() => {
      expect(
        screen.getByText('No pudimos crear la cuenta. Revisa tu conexión e intenta de nuevo.'),
      ).toBeInTheDocument();
    });
  });
});
