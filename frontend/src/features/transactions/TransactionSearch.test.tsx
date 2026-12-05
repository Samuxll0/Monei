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
    totalBalance: 100000,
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
    amount: 12000,
    currency: 'COP',
    occurredOn: '2026-04-10',
    note: 'Café con leche',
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

describe('Búsqueda por texto en listado de movimientos (HU-6.3)', () => {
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

  it('aplica debounce de 300 ms enviando una sola petición, sincroniza URL, muestra totales y permite borrar búsqueda', async () => {
    const user = userEvent.setup();
    const requestedTransactionUrls: string[] = [];

    mockAuthenticatedFetch((url) => {
      if (url.startsWith('/api/v1/transactions?')) {
        requestedTransactionUrls.push(url);
        let body: PagedTransactionsResponse;
        if (url.includes('q=cafe')) {
          body = {
            content: [makeTx({ id: 10, note: 'Café con leche', amount: 12000 })],
            page: 0,
            size: 20,
            totalElements: 1,
            hasNext: false,
            totals: { income: 0, expense: 12000, net: -12000 },
          };
        } else if (url.includes('q=nada')) {
          body = {
            content: [],
            page: 0,
            size: 20,
            totalElements: 0,
            hasNext: false,
            totals: { income: 0, expense: 0, net: 0 },
          };
        } else {
          body = {
            content: [
              makeTx({ id: 10, note: 'Café con leche', amount: 12000 }),
              makeTx({
                id: 11,
                type: 'INCOME',
                categoryId: 2,
                categoryName: 'Salario',
                amount: 100000,
                note: 'Pago nómina',
              }),
            ],
            page: 0,
            size: 20,
            totalElements: 2,
            hasNext: false,
            totals: { income: 100000, expense: 12000, net: 88000 },
          };
        }
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAt('/movimientos');

    expect(await screen.findByText('Café con leche')).toBeInTheDocument();
    expect(screen.getByText('Pago nómina')).toBeInTheDocument();
    expect(requestedTransactionUrls).toEqual(['/api/v1/transactions?page=0&size=20']);

    const searchInput = screen.getByLabelText('Buscar movimientos por nota o etiquetas');
    await user.type(searchInput, 'cafe');

    await waitFor(
      () => {
        expect(screen.getByTestId('current-url').textContent).toBe('/movimientos?q=cafe');
      },
      { timeout: 1500 },
    );

    expect(requestedTransactionUrls).toEqual([
      '/api/v1/transactions?page=0&size=20',
      '/api/v1/transactions?page=0&size=20&q=cafe',
    ]);
    await waitFor(() => {
      expect(screen.queryByText('Pago nómina')).not.toBeInTheDocument();
    });

    const totalsSection = screen.getByLabelText('Totales del período filtrado');
    expect(within(totalsSection).getAllByText(/-.*12\.000/)).toHaveLength(2);

    await user.click(screen.getByRole('button', { name: 'Borrar búsqueda' }));

    await waitFor(() => {
      expect(screen.getByTestId('current-url').textContent).toBe('/movimientos');
    });
    expect(await screen.findByText('Pago nómina')).toBeInTheDocument();

    // Búsqueda sin resultados muestra mensaje claro y acción para volver al listado
    await user.type(searchInput, 'nada');
    expect(
      await screen.findByText('No encontramos movimientos para «nada»'),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Ver todos los movimientos' }));
    expect(await screen.findByText('Pago nómina')).toBeInTheDocument();
  });

  it('persiste q desde URL, se combina con filtros y valida máximo 100 caracteres sin llamar a la API', async () => {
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
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/transactions?')) {
        requestedUrls.push(url);
        return new Response(
          JSON.stringify({
            content: [
              makeTx({
                id: 33,
                note: 'Almuerzo oficina',
                tags: [{ id: 5, name: 'almuerzo' }],
              }),
            ],
            page: 0,
            size: 20,
            totalElements: 1,
            hasNext: false,
            totals: { income: 0, expense: 12000, net: -12000 },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    const first = renderAt('/movimientos?type=EXPENSE&q=almuerzo');

    expect(await screen.findByText('Almuerzo oficina')).toBeInTheDocument();
    expect(screen.getByLabelText('Buscar movimientos por nota o etiquetas')).toHaveValue(
      'almuerzo',
    );
    expect(requestedUrls[0]).toBe('/api/v1/transactions?page=0&size=20&type=EXPENSE&q=almuerzo');

    await user.click(screen.getByRole('button', { name: 'Filtros (1)' }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByLabelText('Efectivo'));
    await user.click(within(dialog).getByRole('button', { name: 'Aplicar filtros' }));

    await waitFor(() => {
      expect(screen.getByTestId('current-url').textContent).toBe(
        '/movimientos?type=EXPENSE&accountIds=20&q=almuerzo',
      );
    });
    expect(requestedUrls.at(-1)).toBe(
      '/api/v1/transactions?page=0&size=20&type=EXPENSE&accountIds=20&q=almuerzo',
    );

    first.unmount();

    // URL con q > 100 caracteres muestra error claro sin disparar petición
    const beforeInvalidCount = requestedUrls.length;
    renderAt(`/movimientos?q=${'a'.repeat(101)}`);
    expect(
      await screen.findByText('La búsqueda no puede superar los 100 caracteres.'),
    ).toBeInTheDocument();
    expect(requestedUrls).toHaveLength(beforeInvalidCount);
  });
});
