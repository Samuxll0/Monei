import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { type AccountsListResponse } from '../accounts/accountsApi';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { type CategoryItem } from '../categories/categoriesApi';
import { type PagedTransactionsResponse, type TransactionItem } from './transactionsApi';
import { TransactionsPage } from './TransactionsPage';

const ACCOUNTS_FIXTURE: AccountsListResponse = {
  accounts: [
    {
      id: 10,
      name: 'Banco Principal',
      type: 'BANK',
      currency: 'COP',
      initialBalance: 500000,
      balance: 500000,
      archived: false,
      isDefault: false,
      hasTransactions: true,
      createdAt: '2026-03-01T10:00:00Z',
      updatedAt: '2026-03-01T10:00:00Z',
    },
    {
      id: 20,
      name: 'Efectivo',
      type: 'CASH',
      currency: 'COP',
      initialBalance: 100000,
      balance: 100000,
      archived: false,
      isDefault: true,
      hasTransactions: true,
      createdAt: '2026-03-01T10:00:00Z',
      updatedAt: '2026-03-01T10:00:00Z',
    },
  ],
  summary: {
    totalBalance: 600000,
    currency: 'COP',
    hasMultipleCurrencies: false,
    warning: null,
  },
};

const EXPENSE_CATEGORIES_FIXTURE: CategoryItem[] = [
  {
    id: 1,
    name: 'Alimentación',
    type: 'EXPENSE',
    color: '#F97316',
    icon: 'utensils',
    parentId: null,
    isDefault: true,
    transactionCount: 2,
    children: [
      {
        id: 101,
        name: 'Restaurantes',
        type: 'EXPENSE',
        color: '#EF4444',
        icon: 'utensils',
        parentId: 1,
        isDefault: false,
        transactionCount: 1,
        children: [],
      },
    ],
  },
];

const INCOME_CATEGORIES_FIXTURE: CategoryItem[] = [
  {
    id: 2,
    name: 'Salario',
    type: 'INCOME',
    color: '#10B981',
    icon: 'briefcase',
    parentId: null,
    isDefault: true,
    transactionCount: 1,
    children: [],
  },
];

function LocationDisplay() {
  const location = useLocation();
  return <div data-testid="current-url">{`${location.pathname}${location.search}`}</div>;
}

function makeTx(overrides: Partial<TransactionItem> & { id: number }): TransactionItem {
  return {
    type: 'EXPENSE',
    accountId: 20,
    accountName: 'Efectivo',
    accountBalance: null,
    toAccountId: null,
    toAccountName: null,
    toAccountBalance: null,
    categoryId: 1,
    categoryName: 'Alimentación',
    categoryColor: '#F97316',
    categoryIcon: 'utensils',
    amount: 25000,
    currency: 'COP',
    occurredOn: '2026-04-10',
    note: 'Almuerzo filtrado',
    source: 'APP',
    tags: [],
    createdAt: '2026-04-10T12:00:00Z',
    ...overrides,
  };
}

function renderAt(initialEntry: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route
                path="/movimientos"
                element={
                  <>
                    <TransactionsPage />
                    <LocationDisplay />
                  </>
                }
              />
              <Route path="/movimientos/nuevo" element={<h1>Nuevo</h1>} />
              <Route path="/cuentas" element={<h1>Cuentas</h1>} />
            </Route>
            <Route path="/login" element={<h1>Login</h1>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

function mockAuthenticatedFetch(
  customHandler: (url: string, init?: RequestInit) => Promise<Response> | Response,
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
    return customHandler(url, init);
  });
}

describe('Filtros en listado de movimientos (HU-6.2)', () => {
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

  it('aplica filtros combinados desde el panel, actualiza URL, muestra chips y totales del backend', async () => {
    const user = userEvent.setup();
    const requestedTransactionUrls: string[] = [];

    mockAuthenticatedFetch((url) => {
      if (url.startsWith('/api/v1/accounts')) {
        return new Response(JSON.stringify(ACCOUNTS_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=INCOME') {
        return new Response(JSON.stringify(INCOME_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/transactions?')) {
        requestedTransactionUrls.push(url);
        const isFiltered = url.includes('from=2026-04-01');
        const body: PagedTransactionsResponse = isFiltered
          ? {
              content: [makeTx({ id: 50, amount: 25000, note: 'Corrientazo' })],
              page: 0,
              size: 20,
              totalElements: 1,
              hasNext: false,
              totals: { income: 0, expense: 25000, net: -25000 },
            }
          : {
              content: [
                makeTx({ id: 50, amount: 25000, note: 'Corrientazo' }),
                makeTx({
                  id: 51,
                  type: 'INCOME',
                  categoryId: 2,
                  categoryName: 'Salario',
                  amount: 100000,
                  note: 'Bono',
                }),
              ],
              page: 0,
              size: 20,
              totalElements: 2,
              hasNext: false,
              totals: { income: 100000, expense: 25000, net: 75000 },
            };
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAt('/movimientos');

    expect(await screen.findByText('Corrientazo')).toBeInTheDocument();
    expect(screen.getByText('Bono')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Filtros' }));
    const dialog = await screen.findByRole('dialog');

    await user.type(within(dialog).getByLabelText('Desde'), '2026-04-01');
    await user.type(within(dialog).getByLabelText('Hasta'), '2026-04-30');
    await user.click(within(dialog).getByRole('button', { name: 'Gasto' }));

    const foodCheckbox = await within(dialog).findByLabelText('Alimentación');
    await user.click(foodCheckbox);
    await user.click(within(dialog).getByLabelText('Efectivo'));

    await user.type(within(dialog).getByLabelText('Monto mínimo'), '10000');
    await user.type(within(dialog).getByLabelText('Monto máximo'), '50000');

    await user.click(within(dialog).getByRole('button', { name: 'Aplicar filtros' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });

    expect(screen.getByTestId('current-url').textContent).toBe(
      '/movimientos?from=2026-04-01&to=2026-04-30&type=EXPENSE&categoryIds=1&accountIds=20&minAmount=10000&maxAmount=50000',
    );
    expect(requestedTransactionUrls.at(-1)).toBe(
      '/api/v1/transactions?page=0&size=20&from=2026-04-01&to=2026-04-30&type=EXPENSE&categoryIds=1&accountIds=20&minAmount=10000&maxAmount=50000',
    );

    expect(screen.getByText('Desde: 01/04/2026')).toBeInTheDocument();
    expect(screen.getByText('Hasta: 30/04/2026')).toBeInTheDocument();
    expect(screen.getByText('Tipo: Gasto')).toBeInTheDocument();
    expect(screen.getByText('Categoría: Alimentación')).toBeInTheDocument();
    expect(screen.getByText('Cuenta: Efectivo')).toBeInTheDocument();
    expect(screen.getByText(/Mín:.*10\.000/)).toBeInTheDocument();
    expect(screen.getByText(/Máx:.*50\.000/)).toBeInTheDocument();

    const totalsSection = screen.getByLabelText('Totales del período filtrado');
    expect(within(totalsSection).getByText(/\+.*0/)).toBeInTheDocument();
    expect(within(totalsSection).getAllByText(/-.*25\.000/)).toHaveLength(2);
    expect(screen.queryByText('Bono')).not.toBeInTheDocument();
  });

  it('persiste filtros al cargar desde URL, permite quitar un chip y limpiar todos los filtros', async () => {
    const user = userEvent.setup();
    const requestedUrls: string[] = [];

    mockAuthenticatedFetch((url) => {
      if (url.startsWith('/api/v1/accounts')) {
        return new Response(JSON.stringify(ACCOUNTS_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=INCOME') {
        return new Response(JSON.stringify(INCOME_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/transactions?')) {
        requestedUrls.push(url);
        const empty = url.includes('type=EXPENSE') && url.includes('categoryIds=1');
        const body: PagedTransactionsResponse = {
          content: empty ? [] : [makeTx({ id: 70, note: 'Resultado tras quitar chip' })],
          page: 0,
          size: 20,
          totalElements: empty ? 0 : 1,
          hasNext: false,
          totals: { income: 0, expense: empty ? 0 : 25000, net: empty ? 0 : -25000 },
        };
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAt('/movimientos?type=EXPENSE&categoryIds=1&accountIds=20');

    expect(
      await screen.findByText('No encontramos movimientos con estos filtros'),
    ).toBeInTheDocument();
    expect(await screen.findByText('Categoría: Alimentación')).toBeInTheDocument();
    expect(await screen.findByText('Cuenta: Efectivo')).toBeInTheDocument();
    expect(requestedUrls[0]).toBe(
      '/api/v1/transactions?page=0&size=20&type=EXPENSE&categoryIds=1&accountIds=20',
    );

    await user.click(screen.getByRole('button', { name: 'Quitar filtro Categoría: Alimentación' }));

    expect(await screen.findByText('Resultado tras quitar chip')).toBeInTheDocument();
    expect(screen.getByTestId('current-url').textContent).toBe(
      '/movimientos?type=EXPENSE&accountIds=20',
    );

    await user.click(screen.getByRole('button', { name: 'Limpiar filtros' }));

    await waitFor(() => {
      expect(screen.getByTestId('current-url').textContent).toBe('/movimientos');
    });
    expect(requestedUrls.at(-1)).toBe('/api/v1/transactions?page=0&size=20');
  });

  it('muestra mensajes claros ante rangos inválidos en el panel y en la URL sin enviar peticiones inválidas', async () => {
    const user = userEvent.setup();
    const transactionRequests: string[] = [];

    mockAuthenticatedFetch((url) => {
      if (url.startsWith('/api/v1/accounts')) {
        return new Response(JSON.stringify(ACCOUNTS_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=INCOME') {
        return new Response(JSON.stringify(INCOME_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/transactions?')) {
        transactionRequests.push(url);
        return new Response(
          JSON.stringify({
            content: [makeTx({ id: 1 })],
            page: 0,
            size: 20,
            totalElements: 1,
            hasNext: false,
            totals: { income: 0, expense: 25000, net: -25000 },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    const first = renderAt('/movimientos');
    expect(await screen.findByText('Almuerzo filtrado')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Filtros' }));
    const dialog = await screen.findByRole('dialog');

    await user.type(within(dialog).getByLabelText('Desde'), '2026-05-01');
    await user.type(within(dialog).getByLabelText('Hasta'), '2026-04-01');
    await user.type(within(dialog).getByLabelText('Monto mínimo'), '50000');
    await user.type(within(dialog).getByLabelText('Monto máximo'), '10000');
    await user.click(within(dialog).getByRole('button', { name: 'Aplicar filtros' }));

    expect(
      await within(dialog).findByText('La fecha inicial no puede ser mayor que la fecha final.'),
    ).toBeInTheDocument();
    expect(
      within(dialog).getByText('El monto mínimo no puede ser mayor que el monto máximo.'),
    ).toBeInTheDocument();
    expect(transactionRequests).toHaveLength(1);

    first.unmount();

    // URL con rango inválido no dispara petición de listado y muestra mensaje claro
    renderAt('/movimientos?from=2026-05-01&to=2026-04-01');
    expect(await screen.findByText('Los filtros ingresados no son válidos')).toBeInTheDocument();
    expect(
      screen.getByText('La fecha inicial no puede ser mayor que la fecha final.'),
    ).toBeInTheDocument();
    expect(transactionRequests).toHaveLength(1);
  });
});
