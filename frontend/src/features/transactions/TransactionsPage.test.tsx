import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import {
  getTodayBogotaDate,
  type PagedTransactionsResponse,
  type TransactionItem,
} from './transactionsApi';
import { TransactionsPage } from './TransactionsPage';

function shiftBogotaIsoDate(baseIso: string, deltaDays: number): string {
  const [y = 2026, m = 1, d = 1] = baseIso.split('-').map(Number);
  const shifted = new Date(Date.UTC(y, m - 1, d + deltaDays));
  const year = shifted.getUTCFullYear();
  const month = String(shifted.getUTCMonth() + 1).padStart(2, '0');
  const day = String(shifted.getUTCDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function makeTx(overrides: Partial<TransactionItem> & { id: number }): TransactionItem {
  return {
    type: 'EXPENSE',
    accountId: 10,
    accountName: 'Efectivo',
    accountBalance: null,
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
    note: null,
    source: 'APP',
    tags: [],
    createdAt: '2026-04-01T12:00:00Z',
    ...overrides,
  };
}

function renderTransactionsPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={['/movimientos']}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route path="/movimientos" element={<TransactionsPage />} />
              <Route path="/movimientos/nuevo" element={<h1>Nuevo movimiento</h1>} />
              <Route path="/movimientos/:id/editar" element={<h1>Editar movimiento</h1>} />
            </Route>
            <Route path="/login" element={<h1>Inicia sesión</h1>} />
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

describe('Listado de movimientos (HU-6.1)', () => {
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

  it('renderiza gastos, ingresos, transferencias y cuentas archivadas agrupados por día en orden descendente', async () => {
    const today = getTodayBogotaDate();
    const yesterday = shiftBogotaIsoDate(today, -1);
    const older = shiftBogotaIsoDate(today, -3);

    const items: TransactionItem[] = [
      makeTx({
        id: 30,
        type: 'EXPENSE',
        accountName: 'Billetera Vieja',
        categoryName: 'Restaurantes',
        categoryColor: '#EA580C',
        amount: 25000,
        occurredOn: today,
        note: 'Almuerzo archivada',
        tags: [{ id: 1, name: 'almuerzo' }],
      }),
      makeTx({
        id: 25,
        type: 'TRANSFER',
        accountId: 10,
        accountName: 'Banco',
        toAccountId: 20,
        toAccountName: 'Efectivo',
        categoryId: null,
        categoryName: null,
        categoryColor: null,
        categoryIcon: null,
        amount: 100000,
        occurredOn: yesterday,
        note: 'Retiro cajero',
      }),
      makeTx({
        id: 20,
        type: 'INCOME',
        accountName: 'Banco',
        categoryName: 'Salario',
        categoryColor: '#10B981',
        categoryIcon: 'briefcase',
        amount: 1500000,
        occurredOn: older,
        note: 'Pago quincena',
      }),
    ];

    mockAuthenticatedFetch((url) => {
      if (url === '/api/v1/transactions?page=0&size=20') {
        const body: PagedTransactionsResponse = {
          content: items,
          page: 0,
          size: 20,
          totalElements: items.length,
          hasNext: false,
        };
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/accounts') {
        return new Response(
          JSON.stringify({
            accounts: [
              {
                id: 10,
                name: 'Efectivo',
                type: 'CASH',
                currency: 'COP',
                initialBalance: 0,
                balance: 0,
                archived: false,
                isDefault: true,
                hasTransactions: false,
                createdAt: '2026-04-01T10:00:00Z',
                updatedAt: '2026-04-01T10:00:00Z',
              },
            ],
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

    renderTransactionsPage();

    expect(await screen.findByText('3 movimientos registrados')).toBeInTheDocument();

    const headings = screen.getAllByRole('heading', { level: 2 });
    expect(headings).toHaveLength(3);
    expect(headings[0]?.textContent).toContain('Hoy ·');
    expect(headings[1]?.textContent).toContain('Ayer ·');

    const todaySection = headings[0]?.closest('section');
    expect(todaySection).not.toBeNull();
    expect(within(todaySection!).getByText('Restaurantes')).toBeInTheDocument();
    expect(within(todaySection!).getByText('Gasto')).toBeInTheDocument();
    expect(within(todaySection!).getByText('Almuerzo archivada')).toBeInTheDocument();
    expect(within(todaySection!).getByText(/Billetera Vieja/)).toBeInTheDocument();
    expect(within(todaySection!).getByText('#almuerzo')).toBeInTheDocument();
    const expenseAmount = within(todaySection!).getByText((text, el) => el?.tagName === 'P' && text.startsWith('-'));
    expect(expenseAmount.className).toContain('text-red-700');

    const yesterdaySection = headings[1]?.closest('section');
    expect(yesterdaySection).not.toBeNull();
    expect(within(yesterdaySection!).getByText('Banco → Efectivo')).toBeInTheDocument();
    expect(within(yesterdaySection!).getByText('Transferencia')).toBeInTheDocument();
    const transferAmount = within(yesterdaySection!).getByText(
      (text, el) => el?.tagName === 'P' && text.includes('100.000'),
    );
    expect(transferAmount.className).toContain('text-slate-700');
    expect(transferAmount.textContent).not.toMatch(/^[+-]/);

    const olderSection = headings[2]?.closest('section');
    expect(olderSection).not.toBeNull();
    expect(within(olderSection!).getByText('Salario')).toBeInTheDocument();
    expect(within(olderSection!).getByText('Ingreso')).toBeInTheDocument();
    const incomeAmount = within(olderSection!).getByText((text, el) => el?.tagName === 'P' && text.startsWith('+'));
    expect(incomeAmount.className).toContain('text-emerald-700');
  });

  it('carga la página siguiente con Cargar más, fusiona días divididos y deduplica por id', async () => {
    const user = userEvent.setup();
    const requestedUrls: string[] = [];

    const page0Items: TransactionItem[] = [
      makeTx({ id: 105, note: 'Movimiento 105', occurredOn: '2026-04-05' }),
      makeTx({ id: 104, note: 'Movimiento 104', occurredOn: '2026-04-04' }),
    ];
    // Simula que entre página 0 y página 1 se registró un movimiento nuevo (106),
    // desplazando el 104 a la página 1, y un segundo movimiento del mismo día 2026-04-04.
    const page1Items: TransactionItem[] = [
      makeTx({ id: 104, note: 'Movimiento 104', occurredOn: '2026-04-04' }),
      makeTx({ id: 103, note: 'Movimiento 103', occurredOn: '2026-04-04' }),
      makeTx({ id: 102, note: 'Movimiento 102', occurredOn: '2026-04-03' }),
    ];

    mockAuthenticatedFetch((url) => {
      requestedUrls.push(url);
      if (url === '/api/v1/transactions?page=0&size=20') {
        const body: PagedTransactionsResponse = {
          content: page0Items,
          page: 0,
          size: 20,
          totalElements: 4,
          hasNext: true,
        };
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions?page=1&size=20') {
        const body: PagedTransactionsResponse = {
          content: page1Items,
          page: 1,
          size: 20,
          totalElements: 5,
          hasNext: false,
        };
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/accounts') {
        return new Response(
          JSON.stringify({
            accounts: [
              {
                id: 10,
                name: 'Efectivo',
                type: 'CASH',
                currency: 'COP',
                initialBalance: 0,
                balance: 0,
                archived: false,
                isDefault: true,
                hasTransactions: false,
                createdAt: '2026-04-01T10:00:00Z',
                updatedAt: '2026-04-01T10:00:00Z',
              },
            ],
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

    renderTransactionsPage();

    expect(await screen.findByText('Movimiento 105')).toBeInTheDocument();
    expect(screen.getByText('Movimiento 104')).toBeInTheDocument();

    const loadMoreBtn = screen.getByRole('button', { name: 'Cargar más' });
    await user.click(loadMoreBtn);

    expect(await screen.findByText('Movimiento 103')).toBeInTheDocument();
    expect(screen.getByText('Movimiento 102')).toBeInTheDocument();

    // El id 104 apareció en ambas páginas pero solo se renderiza una vez
    expect(screen.getAllByText('Movimiento 104')).toHaveLength(1);

    // 2026-04-04 quedó agrupado en una única sección con 104 y 103 juntos
    const dayHeadings = screen.getAllByRole('heading', { level: 2 });
    expect(dayHeadings).toHaveLength(3);

    expect(screen.queryByRole('button', { name: 'Cargar más' })).not.toBeInTheDocument();
    expect(requestedUrls).toEqual([
      '/api/v1/transactions?page=0&size=20',
      '/api/v1/transactions?page=1&size=20',
    ]);
  });

  it('muestra estados de carga inicial, vacío y errores con reintento tanto inicial como de siguiente página', async () => {
    const user = userEvent.setup();
    let scenario: 'initial-loading' | 'initial-error' | 'empty' | 'next-page-error' =
      'initial-loading';
    let initialAttempts = 0;
    let nextPageAttempts = 0;
    let resolveInitialFetch: ((res: Response) => void) | null = null;

    mockAuthenticatedFetch((url) => {
      if (url === '/api/v1/transactions?page=0&size=20') {
        initialAttempts += 1;
        if (scenario === 'initial-loading' && initialAttempts === 1) {
          return new Promise<Response>((resolve) => {
            resolveInitialFetch = resolve;
          });
        }
        if (scenario === 'empty') {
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
        return new Response(
          JSON.stringify({
            content: [makeTx({ id: 1, note: 'Primera página', occurredOn: '2026-04-05' })],
            page: 0,
            size: 20,
            totalElements: 2,
            hasNext: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/transactions?page=1&size=20') {
        nextPageAttempts += 1;
        if (nextPageAttempts === 1) {
          return new Response(JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Error' }), {
            status: 500,
            headers: { 'Content-Type': 'application/json' },
          });
        }
        return new Response(
          JSON.stringify({
            content: [makeTx({ id: 2, note: 'Segunda página', occurredOn: '2026-04-04' })],
            page: 1,
            size: 20,
            totalElements: 2,
            hasNext: false,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts') {
        return new Response(
          JSON.stringify({
            accounts: [
              {
                id: 10,
                name: 'Efectivo',
                type: 'CASH',
                currency: 'COP',
                initialBalance: 0,
                balance: 0,
                archived: false,
                isDefault: true,
                hasTransactions: false,
                createdAt: '2026-04-01T10:00:00Z',
                updatedAt: '2026-04-01T10:00:00Z',
              },
            ],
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

    const firstRender = renderTransactionsPage();

    expect(await screen.findByText('Cargando tus movimientos…')).toBeInTheDocument();
    await waitFor(() => {
      expect(resolveInitialFetch).not.toBeNull();
    });
    scenario = 'initial-error';
    resolveInitialFetch!(
      new Response(JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Error' }), {
        status: 500,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    expect(await screen.findByText('No pudimos cargar tus movimientos')).toBeInTheDocument();

    scenario = 'next-page-error';
    await user.click(screen.getByRole('button', { name: 'Reintentar' }));
    expect(await screen.findByText('Primera página')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Cargar más' }));
    expect(
      await screen.findByText(
        'No pudimos cargar más movimientos. Revisa tu conexión e intenta de nuevo.',
      ),
    ).toBeInTheDocument();

    const retryButtons = screen.getAllByRole('button', { name: 'Reintentar' });
    await user.click(retryButtons[0]!);
    expect(await screen.findByText('Segunda página')).toBeInTheDocument();

    firstRender.unmount();

    scenario = 'empty';
    renderTransactionsPage();
    expect(await screen.findByText('Aún no tienes movimientos registrados')).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Registrar mi primer movimiento' }),
    ).toHaveAttribute('href', '/movimientos/nuevo');

    await waitFor(() => {
      expect(initialAttempts).toBe(3);
    });
  });

  it('muestra la insignia WhatsApp únicamente en movimientos con source WHATSAPP', async () => {
    const today = getTodayBogotaDate();
    const items = [
      makeTx({
        id: 101,
        type: 'EXPENSE',
        categoryName: 'Alimentación',
        amount: 20000,
        occurredOn: today,
        note: 'Almuerzo por WhatsApp',
        source: 'WHATSAPP',
      }),
      makeTx({
        id: 102,
        type: 'EXPENSE',
        categoryName: 'Transporte',
        amount: 8000,
        occurredOn: today,
        note: 'Bus desde la app',
        source: 'APP',
      }),
    ];

    mockAuthenticatedFetch((url) => {
      if (url === '/api/v1/transactions?page=0&size=20') {
        const body: PagedTransactionsResponse = {
          content: items,
          page: 0,
          size: 20,
          totalElements: items.length,
          hasNext: false,
        };
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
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
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderTransactionsPage();

    expect(await screen.findByText('Almuerzo por WhatsApp')).toBeInTheDocument();
    expect(screen.getAllByText('WhatsApp')).toHaveLength(1);
  });
});
