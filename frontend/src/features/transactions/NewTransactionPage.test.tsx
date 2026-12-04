import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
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

const INCOME_CATEGORIES_FIXTURE: CategoryItem[] = [
  {
    id: 2,
    name: 'Salario',
    type: 'INCOME',
    color: '#10B981',
    icon: 'briefcase',
    parentId: null,
    isDefault: true,
    transactionCount: 0,
    children: [],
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
              <Route path="/movimientos/:id/editar" element={<NewTransactionPage />} />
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
          toAccountId: null,
          toAccountName: null,
          toAccountBalance: null,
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
    expect(screen.getByText('Elige una categoría.')).toBeInTheDocument();

    await user.clear(amountInput);
    await user.type(amountInput, '1e5');
    await user.click(screen.getByRole('button', { name: 'Guardar gasto' }));
    expect(
      await screen.findByText(
        'Ingresa un monto válido sin letras, negativos ni notación científica.',
      ),
    ).toBeInTheDocument();

    await user.clear(amountInput);
    await user.type(amountInput, '10,123');
    await user.click(screen.getByRole('button', { name: 'Guardar gasto' }));
    expect(await screen.findByText('El monto admite máximo 2 decimales.')).toBeInTheDocument();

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

    const fab = await screen.findByRole('link', { name: 'Registrar movimiento' });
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

  it('permite cambiar a Ingreso, limpia la categoría previa, cambia el botón principal y muestra + con color de ingreso en /movimientos', async () => {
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
      if (url === '/api/v1/categories?type=INCOME' && method === 'GET') {
        return new Response(JSON.stringify(INCOME_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/tags') && method === 'GET') {
        return new Response(JSON.stringify([{ id: 9, name: 'nomina' }]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions' && method === 'POST') {
        capturedBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        const created = {
          id: 105,
          type: 'INCOME' as const,
          accountId: 20,
          accountName: 'Efectivo',
          accountBalance: 1350000.5,
          toAccountId: null,
          toAccountName: null,
          toAccountBalance: null,
          categoryId: 2,
          categoryName: 'Salario',
          categoryColor: '#10B981',
          categoryIcon: 'briefcase',
          amount: 1250000.5,
          currency: 'COP' as const,
          occurredOn: today,
          note: 'Pago quincena',
          source: 'APP' as const,
          tags: [{ id: 9, name: 'nomina' }],
          createdAt: '2026-04-02T14:00:00Z',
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

    const expenseSelect = (await screen.findByLabelText('Categoría de gasto')) as HTMLSelectElement;
    await user.selectOptions(expenseSelect, '1');
    expect(expenseSelect.value).toBe('1');

    expect(screen.getByRole('button', { name: 'Transferencia' })).toBeEnabled();

    await user.click(screen.getByRole('button', { name: 'Ingreso' }));

    const incomeSelect = (await screen.findByLabelText('Categoría de ingreso')) as HTMLSelectElement;
    expect(incomeSelect.value).toBe('');
    expect(await screen.findByRole('option', { name: 'Salario' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'Alimentación' })).not.toBeInTheDocument();

    const submitButton = screen.getByRole('button', { name: 'Guardar ingreso' });
    expect(submitButton.className).toContain('bg-emerald-700');

    await user.type(screen.getByLabelText('Monto del ingreso'), '1250000,50');
    await user.selectOptions(incomeSelect, '2');
    await user.type(screen.getByLabelText('Nota (opcional)'), '  Pago quincena ');
    await user.type(screen.getByLabelText('Etiquetas (opcional)'), 'nomina{enter}');

    await user.click(submitButton);

    await waitFor(() => {
      expect(capturedBody).not.toBeNull();
    });
    expect(capturedBody).toEqual({
      type: 'INCOME',
      amount: '1250000.50',
      accountId: 20,
      categoryId: 2,
      occurredOn: today,
      note: 'Pago quincena',
      tags: ['nomina'],
    });

    expect(await screen.findByText('Ingreso guardado correctamente.')).toBeInTheDocument();
    expect(await screen.findByText('Salario')).toBeInTheDocument();
    const amountText = screen.getByText((content, element) => {
      return element?.tagName === 'P' && content.startsWith('+');
    });
    expect(amountText.className).toContain('text-emerald-700');
  });

  it('permite cambiar a Transferencia, oculta categoría, valida origen distinto de destino y muestra Cuenta A → Cuenta B en tono neutro', async () => {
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
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions' && method === 'POST') {
        capturedBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        const created = {
          id: 120,
          type: 'TRANSFER' as const,
          accountId: 20,
          accountName: 'Efectivo',
          accountBalance: 50000,
          toAccountId: 10,
          toAccountName: 'Cuenta Banco',
          toAccountBalance: 550000,
          categoryId: null,
          categoryName: null,
          categoryColor: null,
          categoryIcon: null,
          amount: 50000,
          currency: 'COP' as const,
          occurredOn: today,
          note: 'Depósito banco',
          source: 'APP' as const,
          tags: [],
          createdAt: '2026-04-03T15:00:00Z',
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

    await screen.findByLabelText('Categoría de gasto');
    await user.click(screen.getByRole('button', { name: 'Transferencia' }));

    expect(screen.queryByLabelText('Categoría de gasto')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Categoría de ingreso')).not.toBeInTheDocument();

    const originSelect = (await screen.findByLabelText('Desde')) as HTMLSelectElement;
    const destSelect = screen.getByLabelText('Hacia') as HTMLSelectElement;
    expect(originSelect.value).toBe('20');
    expect(destSelect.value).toBe('10');

    const submitButton = screen.getByRole('button', { name: 'Guardar transferencia' });
    expect(submitButton.className).toContain('bg-slate-800');

    await user.type(screen.getByLabelText('Monto a transferir'), '50000');
    await user.selectOptions(destSelect, '20');
    await user.click(submitButton);

    expect(
      await screen.findByText('La cuenta de origen y destino deben ser diferentes.'),
    ).toBeInTheDocument();
    expect(capturedBody).toBeNull();

    await user.selectOptions(destSelect, '10');
    await user.type(screen.getByLabelText('Nota (opcional)'), '  Depósito banco  ');
    await user.click(submitButton);

    await waitFor(() => {
      expect(capturedBody).not.toBeNull();
    });
    expect(capturedBody).toEqual({
      type: 'TRANSFER',
      amount: '50000',
      accountId: 20,
      toAccountId: 10,
      occurredOn: today,
      note: 'Depósito banco',
    });

    expect(await screen.findByText('Transferencia guardada correctamente.')).toBeInTheDocument();
    expect(await screen.findByText('Efectivo → Cuenta Banco')).toBeInTheDocument();
    const amountText = screen.getByText((content, element) => {
      return element?.tagName === 'P' && content.includes('50.000');
    });
    expect(amountText.className).toContain('text-slate-700');
    expect(amountText.textContent).not.toMatch(/^[+-]/);
  });

  it('muestra guía hacia /cuentas en Transferencia cuando hay menos de dos cuentas activas', async () => {
    const user = userEvent.setup();
    mockAuthenticatedFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: [ACCOUNTS_FIXTURE.accounts[1]],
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
      if (url === '/api/v1/categories?type=EXPENSE' && method === 'GET') {
        return new Response(JSON.stringify(EXPENSE_CATEGORIES_FIXTURE), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAppAt('/movimientos/nuevo');

    await screen.findByLabelText('Categoría de gasto');
    await user.click(screen.getByRole('button', { name: 'Transferencia' }));

    expect(
      await screen.findByText(
        'Necesitas al menos dos cuentas activas para hacer una transferencia.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Crear otra cuenta' })).toHaveAttribute(
      'href',
      '/cuentas',
    );

    await user.click(screen.getByRole('button', { name: 'Gasto' }));
    expect(await screen.findByLabelText('Categoría de gasto')).toBeInTheDocument();
  });

  it('navega desde Editar en /movimientos, precarga datos, permite cambiar tipo y guarda con PUT', async () => {
    const user = userEvent.setup();
    let capturedPutBody: Record<string, unknown> | null = null;
    const existingItem = {
      id: 99,
      type: 'EXPENSE' as const,
      accountId: 20,
      accountName: 'Efectivo',
      accountBalance: 85000,
      toAccountId: null,
      toAccountName: null,
      toAccountBalance: null,
      categoryId: 1,
      categoryName: 'Alimentación',
      categoryColor: '#F97316',
      categoryIcon: 'utensils',
      amount: 15000,
      currency: 'COP' as const,
      occurredOn: '2026-04-01',
      note: 'Almuerzo original',
      source: 'APP' as const,
      tags: [{ id: 7, name: 'almuerzo' }],
      createdAt: '2026-04-01T12:00:00Z',
    };
    let listedItem = { ...existingItem };

    mockAuthenticatedFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url.startsWith('/api/v1/accounts') && method === 'GET') {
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
      if (url === '/api/v1/categories?type=INCOME' && method === 'GET') {
        return new Response(JSON.stringify(INCOME_CATEGORIES_FIXTURE), {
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
      if (url.startsWith('/api/v1/transactions?') && method === 'GET') {
        return new Response(
          JSON.stringify({
            content: [listedItem],
            page: 0,
            size: 20,
            totalElements: 1,
            hasNext: false,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/transactions/99' && method === 'GET') {
        return new Response(JSON.stringify(existingItem), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions/99' && method === 'PUT') {
        capturedPutBody = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>;
        listedItem = {
          ...existingItem,
          type: 'INCOME' as unknown as typeof existingItem.type,
          categoryId: 2,
          categoryName: 'Salario',
          categoryColor: '#10B981',
          categoryIcon: 'briefcase',
          amount: 45000,
          note: 'Reembolso editado',
          tags: [{ id: 7, name: 'almuerzo' }],
        };
        return new Response(JSON.stringify(listedItem), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAppAt('/movimientos');

    const editLink = await screen.findByRole('link', { name: 'Editar movimiento Alimentación' });
    await user.click(editLink);

    expect(await screen.findByRole('heading', { name: 'Editar movimiento' })).toBeInTheDocument();

    const amountInput = (await screen.findByLabelText('Monto del gasto')) as HTMLInputElement;
    expect(amountInput.value).toBe('15.000');
    expect((screen.getByLabelText('Nota (opcional)') as HTMLInputElement).value).toBe(
      'Almuerzo original',
    );
    expect(screen.getByText('#almuerzo')).toBeInTheDocument();

    await user.clear(amountInput);
    await user.type(amountInput, '45000');
    await user.click(screen.getByRole('button', { name: 'Ingreso' }));

    const incomeSelect = (await screen.findByLabelText('Categoría de ingreso')) as HTMLSelectElement;
    expect(incomeSelect.value).toBe('');
    await user.selectOptions(incomeSelect, '2');

    const noteInput = screen.getByLabelText('Nota (opcional)');
    await user.clear(noteInput);
    await user.type(noteInput, 'Reembolso editado');

    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }));

    await waitFor(() => {
      expect(capturedPutBody).not.toBeNull();
    });
    expect(capturedPutBody).toEqual({
      type: 'INCOME',
      amount: '45000',
      accountId: 20,
      categoryId: 2,
      occurredOn: '2026-04-01',
      note: 'Reembolso editado',
      tags: ['almuerzo'],
    });

    expect(await screen.findByText('Movimiento actualizado correctamente.')).toBeInTheDocument();
    expect(await screen.findByText('Salario')).toBeInTheDocument();
  });

  it('muestra error claro cuando el movimiento a editar no existe (404)', async () => {
    mockAuthenticatedFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url.startsWith('/api/v1/accounts') && method === 'GET') {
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
      if (url === '/api/v1/transactions/999' && method === 'GET') {
        return new Response(
          JSON.stringify({
            code: 'NOT_FOUND',
            message: 'Movimiento no encontrado.',
            details: [],
          }),
          { status: 404, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAppAt('/movimientos/999/editar');

    expect(await screen.findByText('No encontramos este movimiento')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Volver a movimientos' })).toHaveAttribute(
      'href',
      '/movimientos',
    );
  });

  it('muestra confirmación con monto y nota al eliminar en /movimientos, cancela sin borrar y elimina al confirmar', async () => {
    const user = userEvent.setup();
    let deleteCount = 0;
    let items: PagedTransactionsResponse['content'] = [
      {
        id: 99,
        type: 'EXPENSE',
        accountId: 20,
        accountName: 'Efectivo',
        accountBalance: 85000,
        toAccountId: null,
        toAccountName: null,
        toAccountBalance: null,
        categoryId: 1,
        categoryName: 'Alimentación',
        categoryColor: '#F97316',
        categoryIcon: 'utensils',
        amount: 15000,
        currency: 'COP',
        occurredOn: '2026-04-01',
        note: 'Almuerzo equivocado',
        source: 'APP',
        tags: [],
        createdAt: '2026-04-01T12:00:00Z',
      },
    ];

    mockAuthenticatedFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url.startsWith('/api/v1/transactions?') && method === 'GET') {
        return new Response(
          JSON.stringify({
            content: items,
            page: 0,
            size: 20,
            totalElements: items.length,
            hasNext: false,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/transactions/99' && method === 'DELETE') {
        deleteCount += 1;
        items = [];
        return new Response(null, { status: 204 });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAppAt('/movimientos');

    const deleteTrigger = await screen.findByRole('button', {
      name: 'Eliminar movimiento Alimentación',
    });
    await user.click(deleteTrigger);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('¿Eliminar este movimiento?')).toBeInTheDocument();
    expect(within(dialog).getByText('Nota: Almuerzo equivocado')).toBeInTheDocument();
    expect(within(dialog).getByText(/15\.000/)).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Cancelar' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(deleteCount).toBe(0);
    expect(screen.getByText('Alimentación')).toBeInTheDocument();

    await user.click(deleteTrigger);
    const confirmDialog = await screen.findByRole('dialog');
    await user.click(within(confirmDialog).getByRole('button', { name: 'Eliminar' }));

    await waitFor(() => {
      expect(deleteCount).toBe(1);
    });
    expect(await screen.findByText('Movimiento eliminado correctamente.')).toBeInTheDocument();
    expect(await screen.findByText('Aún no tienes movimientos registrados')).toBeInTheDocument();
  });

  it('permite eliminar con confirmación desde la pantalla de edición y vuelve a /movimientos', async () => {
    const user = userEvent.setup();
    let deleteCount = 0;
    const existingItem = {
      id: 99,
      type: 'EXPENSE' as const,
      accountId: 20,
      accountName: 'Efectivo',
      accountBalance: 85000,
      toAccountId: null,
      toAccountName: null,
      toAccountBalance: null,
      categoryId: 1,
      categoryName: 'Alimentación',
      categoryColor: '#F97316',
      categoryIcon: 'utensils',
      amount: 15000,
      currency: 'COP' as const,
      occurredOn: '2026-04-01',
      note: 'Registro duplicado',
      source: 'APP' as const,
      tags: [],
      createdAt: '2026-04-01T12:00:00Z',
    };

    mockAuthenticatedFetch(async (url, init) => {
      const method = init?.method ?? 'GET';
      if (url.startsWith('/api/v1/accounts') && method === 'GET') {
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
      if (url === '/api/v1/transactions/99' && method === 'GET') {
        return new Response(JSON.stringify(existingItem), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions/99' && method === 'DELETE') {
        deleteCount += 1;
        return new Response(null, { status: 204 });
      }
      if (url.startsWith('/api/v1/transactions?') && method === 'GET') {
        return new Response(
          JSON.stringify({
            content: [],
            page: 0,
            size: 20,
            totalElements: 0,
            hasNext: false,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAppAt('/movimientos/99/editar');

    const deleteButton = await screen.findByRole('button', { name: 'Eliminar movimiento' });
    await user.click(deleteButton);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Nota: Registro duplicado')).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Eliminar' }));

    await waitFor(() => {
      expect(deleteCount).toBe(1);
    });
    expect(await screen.findByText('Movimiento eliminado correctamente.')).toBeInTheDocument();
  });
});
