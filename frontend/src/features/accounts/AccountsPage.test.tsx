import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { type AccountsListResponse, type AccountWithBalance } from './accountsApi';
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

function emptyAccountsResponse(): AccountsListResponse {
  return {
    accounts: [],
    summary: {
      totalBalance: 0,
      currency: 'COP',
      hasMultipleCurrencies: false,
      warning: null,
    },
  };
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
    if (url === '/api/v1/accounts' && (init?.method ?? 'GET') === 'GET') {
      return new Response(JSON.stringify(emptyAccountsResponse()), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      });
    }
    throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
  });
}

describe('Cuentas y saldo total (HU-3.1 y HU-3.2)', () => {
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

  it('muestra estado de carga y estado de error con botón Reintentar en GET /api/v1/accounts', async () => {
    const user = userEvent.setup();
    let resolveGet!: (value: Response) => void;
    let getAttempts = 0;

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/accounts' && (init?.method ?? 'GET') === 'GET') {
        getAttempts += 1;
        if (getAttempts === 1) {
          return new Promise<Response>((resolve) => {
            resolveGet = resolve;
          });
        }
        return new Response(JSON.stringify(emptyAccountsResponse()), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAccountsPage();

    expect(await screen.findByText('Cargando tus cuentas…')).toBeInTheDocument();

    resolveGet(new Response('Error interno', { status: 500 }));

    expect(await screen.findByText('No pudimos cargar tus cuentas')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    expect(
      await screen.findByText('Crea tu primera cuenta para empezar'),
    ).toBeInTheDocument();
  });

  it('muestra la tarjeta de saldo total de la API sin sumar en frontend, distingue saldos negativos y avisa en multimoneda', async () => {
    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/accounts' && (init?.method ?? 'GET') === 'GET') {
        // El summary.totalBalance viene fijado por el backend (999000.00 distinto a la suma simple),
        // garantizando que el frontend muestra lo entregado por la API sin sumar en JavaScript.
        const response: AccountsListResponse = {
          accounts: [
            {
              id: 1,
              name: 'Efectivo',
              type: 'CASH',
              currency: 'COP',
              initialBalance: 100000,
              balance: 100000,
              archived: false,
              isDefault: true,
              hasTransactions: false,
              createdAt: '2026-12-02T00:00:00Z',
              updatedAt: '2026-12-02T00:00:00Z',
            },
            {
              id: 2,
              name: 'Tarjeta Visa',
              type: 'CARD',
              currency: 'COP',
              initialBalance: -25000,
              balance: -25000,
              archived: false,
              isDefault: false,
              hasTransactions: false,
              createdAt: '2026-12-02T00:01:00Z',
              updatedAt: '2026-12-02T00:01:00Z',
            },
          ],
          summary: {
            totalBalance: 999000,
            currency: 'COP',
            hasMultipleCurrencies: true,
            warning:
              'El total incluye solo cuentas en COP. Tienes cuentas en otras monedas que no se suman sin conversión.',
          },
        };
        return new Response(JSON.stringify(response), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAccountsPage();

    const summaryCard = await screen.findByRole('region', { name: 'Saldo total' });
    expect(within(summaryCard).getByText(/999\.000(?!,\d)/)).toBeInTheDocument();
    expect(
      within(summaryCard).getByText(/El total incluye solo cuentas en COP/i),
    ).toBeInTheDocument();

    const accountsList = screen.getByRole('region', { name: 'Listado de cuentas' });
    expect(within(accountsList).getByText('Efectivo')).toBeInTheDocument();
    expect(within(accountsList).getByText('Predeterminada')).toBeInTheDocument();

    const negativeAmount = within(accountsList).getByText(/-.*25\.000(?!,\d)/);
    expect(negativeAmount).toHaveClass('text-red-700');
    expect(within(accountsList).getByText('Saldo negativo')).toBeInTheDocument();
  });

  it('muestra estado vacío, abre el formulario con los 4 tipos, inputMode decimal y sin selector de moneda', async () => {
    const user = userEvent.setup();
    mockAuthenticatedUserFetch();

    renderAccountsPage();

    expect(
      await screen.findByText('Crea tu primera cuenta para empezar'),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Crear mi primera cuenta' }));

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
    const accountsStore: AccountWithBalance[] = [];

    const fetchSpy = mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: accountsStore,
            summary: {
              totalBalance: accountsStore.reduce((acc, item) => acc + item.balance, 0),
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts' && method === 'POST') {
        const body = JSON.parse(String(init?.body)) as {
          name: string;
          type: 'CASH' | 'BANK' | 'DIGITAL_WALLET' | 'CARD';
          initialBalance: string;
        };
        const created: AccountWithBalance = {
          id: 10,
          name: body.name,
          type: body.type,
          currency: 'COP',
          initialBalance: Number(body.initialBalance),
          balance: Number(body.initialBalance),
          archived: false,
          isDefault: accountsStore.length === 0,
          hasTransactions: false,
          createdAt: '2026-12-02T00:00:00Z',
          updatedAt: '2026-12-02T00:00:00Z',
        };
        accountsStore.push(created);
        return new Response(JSON.stringify(created), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAccountsPage();
    await user.click(await screen.findByRole('button', { name: 'Nueva cuenta' }));

    const nameInput = screen.getByLabelText('Nombre de la cuenta');
    const balanceInput = screen.getByLabelText('Saldo inicial (COP)');
    const submitButton = screen.getByRole('button', { name: 'Guardar cuenta' });

    await user.click(submitButton);
    expect(await screen.findByText('Ingresa un nombre para la cuenta.')).toBeInTheDocument();

    await user.type(nameInput, '   ');
    await user.click(submitButton);
    expect(await screen.findByText('Ingresa un nombre para la cuenta.')).toBeInTheDocument();

    await user.clear(nameInput);
    await user.type(nameInput, 'a'.repeat(51));
    await user.click(submitButton);
    expect(
      await screen.findByText('El nombre no puede superar los 50 caracteres.'),
    ).toBeInTheDocument();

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

    await user.clear(balanceInput);
    await user.type(balanceInput, '100.123');
    await user.click(submitButton);
    expect(
      await screen.findByText(/Ingresa un monto válido con máximo dos decimales/i),
    ).toBeInTheDocument();

    await user.clear(balanceInput);
    await user.type(balanceInput, '-5000');
    await user.click(submitButton);
    expect(
      await screen.findByText('Solo las cuentas de tipo tarjeta permiten saldo inicial negativo.'),
    ).toBeInTheDocument();

    expect(
      fetchSpy.mock.calls.filter(
        ([reqUrl, reqInit]) => reqUrl === '/api/v1/accounts' && reqInit?.method === 'POST',
      ),
    ).toHaveLength(0);

    await user.click(screen.getByRole('button', { name: /Tarjeta/i }));
    await user.click(submitButton);

    expect(await screen.findByText('Cuenta «Mi Tarjeta» creada correctamente.')).toBeInTheDocument();
    expect(screen.getByText('Mi Tarjeta')).toBeInTheDocument();
    expect(screen.getByText('Predeterminada')).toBeInTheDocument();
  });

  it('muestra estado de carga al crear, actualiza lista y saldo total desde GET /api/v1/accounts', async () => {
    const user = userEvent.setup();
    let resolveCreate!: (value: Response) => void;
    const accountsStore: AccountWithBalance[] = [];

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: accountsStore,
            summary: {
              totalBalance: accountsStore.reduce((acc, item) => acc + item.balance, 0),
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts' && method === 'POST') {
        const body = JSON.parse(String(init?.body)) as {
          name: string;
          type: 'CASH' | 'BANK' | 'DIGITAL_WALLET' | 'CARD';
          initialBalance: string;
        };
        const created: AccountWithBalance = {
          id: accountsStore.length + 1,
          name: body.name,
          type: body.type,
          currency: 'COP',
          initialBalance: Number(body.initialBalance),
          balance: Number(body.initialBalance),
          archived: false,
          isDefault: accountsStore.length === 0,
          hasTransactions: false,
          createdAt: '2026-12-02T00:00:00Z',
          updatedAt: '2026-12-02T00:00:00Z',
        };
        if (accountsStore.length === 0) {
          return new Promise<Response>((resolve) => {
            resolveCreate = (response) => {
              accountsStore.push(created);
              resolve(response);
            };
          });
        }
        accountsStore.push(created);
        return new Response(JSON.stringify(created), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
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
    const listRegion = screen.getByRole('region', { name: 'Listado de cuentas' });
    expect(within(listRegion).getByText('Efectivo')).toBeInTheDocument();
    expect(within(listRegion).getByText('Predeterminada')).toBeInTheDocument();
    expect(within(listRegion).getByText(/50\.000,50/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Nueva cuenta' }));
    await user.type(screen.getByLabelText('Nombre de la cuenta'), 'Nequi');
    await user.click(screen.getByRole('button', { name: /Billetera digital/i }));
    await user.type(screen.getByLabelText('Saldo inicial (COP)'), '80000');
    await user.click(screen.getByRole('button', { name: 'Guardar cuenta' }));

    expect(await screen.findByText('Nequi')).toBeInTheDocument();
    expect(screen.getAllByText('Predeterminada')).toHaveLength(1);
    expect(screen.getByText('2 cuentas activas')).toBeInTheDocument();
    const summaryCard = screen.getByRole('region', { name: 'Saldo total' });
    expect(within(summaryCard).getByText(/130\.000,50/)).toBeInTheDocument();
  });

  it('muestra errores claros ante nombre duplicado (409) y fallo de red al crear', async () => {
    const user = userEvent.setup();
    let attempt = 0;

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(JSON.stringify(emptyAccountsResponse()), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/accounts' && method === 'POST') {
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

  it('reutiliza el formulario en edición precargando nombre y tipo sin saldo inicial y guarda cambios', async () => {
    const user = userEvent.setup();
    let currentAccount: AccountWithBalance = {
      id: 1,
      name: 'Efectivo',
      type: 'CASH',
      currency: 'COP',
      initialBalance: 100000,
      balance: 100000,
      archived: false,
      isDefault: true,
      hasTransactions: false,
      createdAt: '2026-12-02T00:00:00Z',
      updatedAt: '2026-12-02T00:00:00Z',
    };
    let capturedPatchBody: Record<string, unknown> | null = null;

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: [currentAccount],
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
      if (url === '/api/v1/accounts/1' && method === 'PATCH') {
        capturedPatchBody = JSON.parse(String(init?.body)) as Record<string, unknown>;
        currentAccount = {
          ...currentAccount,
          name: String(capturedPatchBody.name),
          type: capturedPatchBody.type as AccountWithBalance['type'],
        };
        return new Response(JSON.stringify(currentAccount), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAccountsPage();

    await user.click(await screen.findByRole('button', { name: 'Editar cuenta Efectivo' }));

    const editSection = screen.getByRole('region', { name: 'Editar cuenta' });
    const nameInput = within(editSection).getByLabelText('Nombre de la cuenta');
    expect(nameInput).toHaveValue('Efectivo');
    expect(within(editSection).getByRole('button', { name: /Efectivo/i })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    expect(within(editSection).queryByLabelText(/Saldo inicial/i)).not.toBeInTheDocument();
    expect(within(editSection).queryByLabelText(/Moneda/i)).not.toBeInTheDocument();

    // Validación de nombre vacío antes de enviar
    await user.clear(nameInput);
    await user.click(within(editSection).getByRole('button', { name: 'Guardar cambios' }));
    expect(await within(editSection).findByText('Ingresa un nombre para la cuenta.')).toBeInTheDocument();

    await user.type(nameInput, 'Cuenta Principal');
    await user.click(within(editSection).getByRole('button', { name: /Banco/i }));
    await user.click(within(editSection).getByRole('button', { name: 'Guardar cambios' }));

    expect(
      await screen.findByText('Cuenta «Cuenta Principal» actualizada correctamente.'),
    ).toBeInTheDocument();
    expect(capturedPatchBody).toEqual({ name: 'Cuenta Principal', type: 'BANK' });

    const listRegion = screen.getByRole('region', { name: 'Listado de cuentas' });
    expect(within(listRegion).getByText('Cuenta Principal')).toBeInTheDocument();
    expect(within(listRegion).getByText(/Banco · COP/)).toBeInTheDocument();
    expect(within(listRegion).getByText(/100\.000(?!,\d)/)).toBeInTheDocument();
  });

  it('muestra error claro ante nombre duplicado (409) y fallo de red al editar', async () => {
    const user = userEvent.setup();
    let patchAttempts = 0;

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: [
              {
                id: 1,
                name: 'Efectivo',
                type: 'CASH',
                currency: 'COP',
                initialBalance: 10000,
                balance: 10000,
                archived: false,
                isDefault: true,
                hasTransactions: false,
                createdAt: '2026-12-02T00:00:00Z',
                updatedAt: '2026-12-02T00:00:00Z',
              },
              {
                id: 2,
                name: 'Banco',
                type: 'BANK',
                currency: 'COP',
                initialBalance: 20000,
                balance: 20000,
                archived: false,
                isDefault: false,
                hasTransactions: false,
                createdAt: '2026-12-02T00:01:00Z',
                updatedAt: '2026-12-02T00:01:00Z',
              },
            ],
            summary: {
              totalBalance: 30000,
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts/1' && method === 'PATCH') {
        patchAttempts += 1;
        if (patchAttempts === 1) {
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
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAccountsPage();

    await user.click(await screen.findByRole('button', { name: 'Editar cuenta Efectivo' }));
    const editSection = screen.getByRole('region', { name: 'Editar cuenta' });
    const nameInput = within(editSection).getByLabelText('Nombre de la cuenta');

    await user.clear(nameInput);
    await user.type(nameInput, 'Banco');
    await user.click(within(editSection).getByRole('button', { name: 'Guardar cambios' }));

    expect(
      await within(editSection).findByText(
        'Ya tienes una cuenta activa con ese nombre. Elige otro nombre.',
      ),
    ).toBeInTheDocument();

    await user.click(within(editSection).getByRole('button', { name: 'Guardar cambios' }));
    await waitFor(() => {
      expect(
        within(editSection).getByText(
          'No pudimos actualizar la cuenta. Revisa tu conexión e intenta de nuevo.',
        ),
      ).toBeInTheDocument();
    });
  });

  it('muestra diálogo de eliminación permanente sin movimientos y borra la cuenta tras confirmar', async () => {
    const user = userEvent.setup();
    let accountsStore: AccountWithBalance[] = [
      {
        id: 1,
        name: 'Efectivo',
        type: 'CASH',
        currency: 'COP',
        initialBalance: 10000,
        balance: 10000,
        archived: false,
        isDefault: true,
        hasTransactions: false,
        createdAt: '2026-12-02T00:00:00Z',
        updatedAt: '2026-12-02T00:00:00Z',
      },
    ];

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: accountsStore,
            summary: {
              totalBalance: accountsStore.reduce((acc, item) => acc + item.balance, 0),
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts/1' && method === 'DELETE') {
        accountsStore = [];
        return new Response(null, { status: 204 });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAccountsPage();

    await user.click(await screen.findByRole('button', { name: 'Eliminar cuenta Efectivo' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText('¿Eliminar «Efectivo»?')).toBeInTheDocument();
    expect(
      within(dialog).getByText(/se eliminará de forma permanente/i),
    ).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Eliminar cuenta' }));

    expect(await screen.findByText('Cuenta «Efectivo» eliminada.')).toBeInTheDocument();
    expect(screen.getByText('Crea tu primera cuenta para empezar')).toBeInTheDocument();
  });

  it('muestra diálogo de archivo cuando tiene movimientos, archiva y actualiza el saldo total', async () => {
    const user = userEvent.setup();
    let accountsStore: AccountWithBalance[] = [
      {
        id: 1,
        name: 'Cuenta Principal',
        type: 'BANK',
        currency: 'COP',
        initialBalance: 100000,
        balance: 100000,
        archived: false,
        isDefault: true,
        hasTransactions: true,
        createdAt: '2026-12-02T00:00:00Z',
        updatedAt: '2026-12-02T00:00:00Z',
      },
      {
        id: 2,
        name: 'Billetera',
        type: 'DIGITAL_WALLET',
        currency: 'COP',
        initialBalance: 50000,
        balance: 50000,
        archived: false,
        isDefault: false,
        hasTransactions: false,
        createdAt: '2026-12-02T00:01:00Z',
        updatedAt: '2026-12-02T00:01:00Z',
      },
    ];

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        const active = accountsStore.filter((item) => !item.archived);
        return new Response(
          JSON.stringify({
            accounts: active,
            summary: {
              totalBalance: active.reduce((acc, item) => acc + item.balance, 0),
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts/1' && method === 'DELETE') {
        accountsStore = accountsStore.map((item) =>
          item.id === 1
            ? { ...item, archived: true, isDefault: false }
            : { ...item, isDefault: true },
        );
        return new Response(JSON.stringify({ archived: true }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAccountsPage();

    await user.click(
      await screen.findByRole('button', { name: 'Eliminar cuenta Cuenta Principal' }),
    );
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText('¿Archivar «Cuenta Principal»?')).toBeInTheDocument();
    expect(
      within(dialog).getByText(/se archivará porque tiene movimientos registrados/i),
    ).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Archivar cuenta' }));

    expect(
      await screen.findByText('Cuenta «Cuenta Principal» archivada. Su historial se conserva.'),
    ).toBeInTheDocument();

    const summaryCard = screen.getByRole('region', { name: 'Saldo total' });
    expect(within(summaryCard).getByText(/50\.000(?!,\d)/)).toBeInTheDocument();
    const listRegion = screen.getByRole('region', { name: 'Listado de cuentas' });
    expect(within(listRegion).queryByText('Cuenta Principal')).not.toBeInTheDocument();
    expect(within(listRegion).getByText('Billetera')).toBeInTheDocument();
  });

  it('expande sección Archivadas, permite restaurar y muestra error 409 si hay choque de nombre', async () => {
    const user = userEvent.setup();
    let accountsStore: AccountWithBalance[] = [
      {
        id: 1,
        name: 'Efectivo',
        type: 'CASH',
        currency: 'COP',
        initialBalance: 80000,
        balance: 80000,
        archived: true,
        isDefault: false,
        hasTransactions: true,
        createdAt: '2026-12-02T00:00:00Z',
        updatedAt: '2026-12-02T00:00:00Z',
      },
      {
        id: 2,
        name: 'Efectivo',
        type: 'BANK',
        currency: 'COP',
        initialBalance: 20000,
        balance: 20000,
        archived: false,
        isDefault: true,
        hasTransactions: false,
        createdAt: '2026-12-02T00:01:00Z',
        updatedAt: '2026-12-02T00:01:00Z',
      },
    ];
    let unarchiveAttempts = 0;

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        const active = accountsStore.filter((item) => !item.archived);
        return new Response(
          JSON.stringify({
            accounts: active,
            summary: {
              totalBalance: active.reduce((acc, item) => acc + item.balance, 0),
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts?includeArchived=true' && method === 'GET') {
        const active = accountsStore.filter((item) => !item.archived);
        return new Response(
          JSON.stringify({
            accounts: accountsStore,
            summary: {
              totalBalance: active.reduce((acc, item) => acc + item.balance, 0),
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts/1/unarchive' && method === 'POST') {
        unarchiveAttempts += 1;
        if (unarchiveAttempts === 1) {
          return new Response(
            JSON.stringify({
              code: 'ACCOUNT_NAME_ALREADY_EXISTS',
              message:
                'Ya tienes una cuenta activa con ese nombre. Renombra la otra cuenta antes de restaurar esta.',
              details: [],
            }),
            { status: 409, headers: { 'Content-Type': 'application/json' } },
          );
        }
        accountsStore = accountsStore.map((item) =>
          item.id === 1 ? { ...item, archived: false } : item,
        );
        return new Response(
          JSON.stringify(accountsStore.find((item) => item.id === 1)),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAccountsPage();

    const archivedSection = await screen.findByRole('region', { name: 'Cuentas archivadas' });
    const toggleButton = within(archivedSection).getByRole('button', { name: /Archivadas/i });
    expect(toggleButton).toHaveAttribute('aria-expanded', 'false');

    await user.click(toggleButton);
    expect(toggleButton).toHaveAttribute('aria-expanded', 'true');

    const restoreButton = await within(archivedSection).findByRole('button', {
      name: 'Restaurar cuenta Efectivo',
    });
    await user.click(restoreButton);

    expect(
      await within(archivedSection).findByText(
        /Ya tienes una cuenta activa con ese nombre\. Renombra la otra cuenta antes de restaurar esta\./i,
      ),
    ).toBeInTheDocument();

    // Segundo intento exitoso tras liberar conflicto
    await user.click(restoreButton);

    expect(
      await screen.findByText('Cuenta «Efectivo» restaurada correctamente.'),
    ).toBeInTheDocument();
    const summaryCard = screen.getByRole('region', { name: 'Saldo total' });
    expect(within(summaryCard).getByText(/100\.000(?!,\d)/)).toBeInTheDocument();
  });

  it('permite marcar una cuenta activa como predeterminada, actualiza el badge y maneja errores', async () => {
    const user = userEvent.setup();
    let defaultCalls = 0;
    let accountsStore: AccountWithBalance[] = [
      {
        id: 1,
        name: 'Efectivo',
        type: 'CASH',
        currency: 'COP',
        initialBalance: 50000,
        balance: 50000,
        archived: false,
        isDefault: true,
        hasTransactions: false,
        createdAt: '2026-04-01T10:00:00Z',
        updatedAt: '2026-04-01T10:00:00Z',
      },
      {
        id: 2,
        name: 'Nequi',
        type: 'DIGITAL_WALLET',
        currency: 'COP',
        initialBalance: 120000,
        balance: 120000,
        archived: false,
        isDefault: false,
        hasTransactions: false,
        createdAt: '2026-04-02T10:00:00Z',
        updatedAt: '2026-04-02T10:00:00Z',
      },
    ];

    mockAuthenticatedUserFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: accountsStore,
            summary: {
              totalBalance: 170000,
              currency: 'COP',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts/2/default' && method === 'POST') {
        defaultCalls += 1;
        if (defaultCalls === 1) {
          return new Response(
            JSON.stringify({
              code: 'INTERNAL_ERROR',
              message: 'No se pudo actualizar la cuenta predeterminada.',
              details: [],
            }),
            { status: 500, headers: { 'Content-Type': 'application/json' } },
          );
        }
        accountsStore = accountsStore.map((item) => ({
          ...item,
          isDefault: item.id === 2,
        }));
        return new Response(
          JSON.stringify(accountsStore.find((item) => item.id === 2)),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAccountsPage();

    const listRegion = await screen.findByRole('region', { name: 'Listado de cuentas' });
    expect(
      within(listRegion).queryByRole('button', { name: 'Marcar Efectivo como predeterminada' }),
    ).not.toBeInTheDocument();

    const makeDefaultBtn = within(listRegion).getByRole('button', {
      name: 'Marcar Nequi como predeterminada',
    });
    expect(makeDefaultBtn.className).toContain('min-h-11');

    // Primer intento falla
    await user.click(makeDefaultBtn);
    expect(
      await screen.findByText('No se pudo actualizar la cuenta predeterminada.'),
    ).toBeInTheDocument();

    // Segundo intento exitoso
    await user.click(makeDefaultBtn);
    expect(
      await screen.findByText('Cuenta «Nequi» marcada como predeterminada.'),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(
        within(listRegion).queryByRole('button', { name: 'Marcar Nequi como predeterminada' }),
      ).not.toBeInTheDocument();
    });
    expect(
      within(listRegion).getByRole('button', { name: 'Marcar Efectivo como predeterminada' }),
    ).toBeInTheDocument();
  });
});
