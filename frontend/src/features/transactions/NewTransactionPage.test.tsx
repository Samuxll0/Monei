import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { type AccountsListResponse } from '../accounts/accountsApi';
import { AccountsPage } from '../accounts/AccountsPage';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { type CategoryItem } from '../categories/categoriesApi';
import { NewTransactionPage } from './NewTransactionPage';
import { getTodayBogotaDate, type PagedTransactionsResponse } from './transactionsApi';
import { TransactionsPage } from './TransactionsPage';

const ACCOUNTS_FIXTURE: AccountsListResponse = {
  accounts: [
    {
      id: 10,
      name: 'Cuenta Banco',
      type: 'BANK',
      currency: 'COP',
      initialBalance: 500000,
      balance: 500000,
      archived: false,
      isDefault: false,
      hasTransactions: false,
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
      hasTransactions: false,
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
    transactionCount: 0,
    children: [
      {
        id: 101,
        name: 'Restaurantes',
        type: 'EXPENSE',
        color: '#EA580C',
        icon: 'utensils',
        parentId: 1,
        isDefault: true,
        transactionCount: 0,
        children: [],
      },
    ],
  },
];

function renderAppAt(initialEntry: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route path="/cuentas" element={<AccountsPage />} />
              <Route path="/movimientos" element={<TransactionsPage />} />
              <Route path="/movimientos/nuevo" element={<NewTransactionPage />} />
            </Route>
            <Route path="/login" element={<h1>Inicia sesión</h1>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

function mockAuthenticatedFetch(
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

describe('Registro rápido de gasto (HU-5.1)', () => {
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

  it('preselecciona cuenta por defecto y fecha actual, valida campos, registra el gasto y redirige a /movimientos', async () => {
    const user = userEvent.setup();
    const today = getTodayBogotaDate();
    let capturedBody: Record<string, unknown> | null = null;
    const savedTransactions: PagedTransactionsResponse['content'] = [];

    mockAuthenticatedFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(JSON.stringify(ACCOUNTS_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=EXPENSE' && method === 'GET') {
        return new Response(JSON.stringify(EXPENSE_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/tags') && method === 'GET') {
        return new Response(JSON.stringify([{ id: 7, name: 'almuerzo' }]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions' && method === 'POST') {
        capturedBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        const created = {
          id: 99,
          type: 'EXPENSE' as const,
          accountId: 20,
          accountName: 'Efectivo',
          accountBalance: 84499.5,
          categoryId: 101,
          categoryName: 'Restaurantes',
          categoryColor: '#EA580C',
          categoryIcon: 'utensils',
          amount: 15500.5,
          currency: 'COP' as const,
          occurredOn: today,
          note: 'Almuerzo equipo',
          source: 'APP' as const,
          tags: [{ id: 7, name: 'almuerzo' }],
          createdAt: '2026-04-01T17:00:00Z',
        };
        savedTransactions.push(created);
        return new Response(JSON.stringify(created), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/transactions?') && method === 'GET') {
        return new Response(
          JSON.stringify({
            content: savedTransactions,
            page: 0,
            size: 20,
            totalElements: savedTransactions.length,
            hasNext: false,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAppAt('/movimientos/nuevo');

    const accountSelect = (await screen.findByLabelText('Cuenta')) as HTMLSelectElement;
    expect(accountSelect.value).toBe('20');
    expect((screen.getByLabelText('Fecha') as HTMLInputElement).value).toBe(today);

    const amountInput = screen.getByLabelText('Monto del gasto');
    await user.type(amountInput, '0');
    await user.click(screen.getByRole('button', { name: 'Guardar gasto' }));

    expect(await screen.findByText('El monto debe ser mayor a 0.')).toBeInTheDocument();
    expect(screen.getByText('Elige una categoría para el gasto.')).toBeInTheDocument();

    await user.clear(amountInput);
    await user.type(amountInput, '15500,50');
    await user.selectOptions(screen.getByLabelText('Categoría de gasto'), '1');
    await user.selectOptions(screen.getByLabelText('Subcategoría (opcional)'), '101');
    await user.type(screen.getByLabelText('Nota (opcional)'), '  Almuerzo equipo  ');
    await user.type(screen.getByLabelText('Etiquetas (opcional)'), '#Almuerzo{enter}');

    await user.click(screen.getByRole('button', { name: 'Guardar gasto' }));

    await waitFor(() => {
      expect(capturedBody).not.toBeNull();
    });
    expect(capturedBody).toEqual({
      type: 'EXPENSE',
      amount: '15500.50',
      accountId: 20,
      categoryId: 101,
      occurredOn: today,
      note: 'Almuerzo equipo',
      tags: ['almuerzo'],
    });

    expect(await screen.findByText('Gasto guardado correctamente.')).toBeInTheDocument();
    expect(await screen.findByText('Restaurantes')).toBeInTheDocument();
    expect(screen.getByText('#almuerzo')).toBeInTheDocument();
  });

  it('muestra estado guía cuando el usuario no tiene cuentas activas', async () => {
    mockAuthenticatedFetch(async (url) => {
      if (url === '/api/v1/accounts') {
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
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAppAt('/movimientos/nuevo');

    expect(
      await screen.findByText('Necesitas al menos una cuenta activa'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Crear mi primera cuenta' })).toHaveAttribute(
      'href',
      '/cuentas',
    );
  });

  it('muestra error del backend y conserva acceso por el FAB desde /cuentas', async () => {
    const user = userEvent.setup();
    mockAuthenticatedFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(JSON.stringify(ACCOUNTS_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=EXPENSE' && method === 'GET') {
        return new Response(JSON.stringify(EXPENSE_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/tags') && method === 'GET') {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions' && method === 'POST') {
        return new Response(
          JSON.stringify({
            code: 'ACCOUNT_ARCHIVED',
            message: 'La cuenta seleccionada está archivada y no admite nuevos movimientos.',
            details: [],
          }),
          { status: 400, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAppAt('/cuentas');

    const fab = await screen.findByRole('link', { name: 'Registrar gasto' });
    await user.click(fab);

    const amountInput = await screen.findByLabelText('Monto del gasto');
    await user.type(amountInput, '8500');
    await user.selectOptions(screen.getByLabelText('Categoría de gasto'), '1');
    await user.click(screen.getByRole('button', { name: 'Guardar gasto' }));

    expect(
      await screen.findByText(
        'La cuenta seleccionada está archivada y no admite nuevos movimientos.',
      ),
    ).toBeInTheDocument();
  });
});
