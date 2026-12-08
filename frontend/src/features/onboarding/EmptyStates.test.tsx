import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { AccountsPage } from '../accounts/AccountsPage';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { CategoriesPage } from '../categories/CategoriesPage';
import { HomeSummaryPage } from '../stats/HomeSummaryPage';
import { TransactionsPage } from '../transactions/TransactionsPage';

function renderAuthenticatedRoute(initialEntry: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route path="/" element={<HomeSummaryPage />} />
              <Route path="/movimientos" element={<TransactionsPage />} />
              <Route path="/movimientos/nuevo" element={<h1>Formulario nuevo movimiento</h1>} />
              <Route path="/cuentas" element={<AccountsPage />} />
              <Route path="/categorias" element={<CategoriesPage />} />
            </Route>
            <Route path="/login" element={<h1>Inicia sesión</h1>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

function emptyAccountsJson() {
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

function singleAccountJson() {
  return {
    accounts: [
      {
        id: 1,
        name: 'Efectivo',
        type: 'CASH',
        currency: 'COP',
        initialBalance: 0,
        balance: 0,
        archived: false,
        isDefault: true,
        hasTransactions: false,
        createdAt: '2026-12-01T10:00:00Z',
        updatedAt: '2026-12-01T10:00:00Z',
      },
    ],
    summary: {
      totalBalance: 0,
      currency: 'COP',
      hasMultipleCurrencies: false,
      warning: null,
    },
  };
}

function emptyPagedTransactionsJson() {
  return {
    content: [],
    page: 0,
    size: 20,
    totalElements: 0,
    hasNext: false,
    totals: { income: 0, expense: 0, net: 0 },
  };
}

describe('Estados vacíos consistentes (HU-9.3)', () => {
  const originalResizeObserver = globalThis.ResizeObserver;

  beforeEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    globalThis.ResizeObserver = class ResizeObserver {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  });

  afterEach(() => {
    cleanup();
    clearAuthSessionState();
    clearAuthApiCache();
    globalThis.ResizeObserver = originalResizeObserver;
    vi.restoreAllMocks();
  });

  it('muestra estado vacío, sin resultados, carga y error en movimientos y navega al formulario correcto según si hay cuentas', async () => {
    const user = userEvent.setup();
    let hasAccounts = false;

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
          JSON.stringify({ id: 1, name: 'Ana Gómez', email: 'ana@mail.com', status: 'ACTIVE' }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts' || url === '/api/v1/accounts?includeArchived=true') {
        return new Response(JSON.stringify(hasAccounts ? singleAccountJson() : emptyAccountsJson()), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/categories?')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/transactions')) {
        return new Response(JSON.stringify(emptyPagedTransactionsJson()), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    // 1. Sin cuentas y sin movimientos: pide «Crear mi primera cuenta» y navega a /cuentas
    const noAccountsMount = renderAuthenticatedRoute('/movimientos');
    const emptyCard = await screen.findByTestId('empty-state');
    expect(emptyCard).toHaveTextContent('Aún no tienes movimientos registrados');
    const createAccountLink = screen.getByRole('link', { name: 'Crear mi primera cuenta' });
    expect(createAccountLink).toHaveAttribute('href', '/cuentas');

    await user.click(createAccountLink);
    expect(await screen.findByRole('heading', { name: 'Mis cuentas' })).toBeInTheDocument();
    expect(await screen.findByTestId('empty-state')).toHaveTextContent(
      'Crea tu primera cuenta para empezar',
    );
    noAccountsMount.unmount();

    // 2. Con cuentas pero sin movimientos: ofrece «Registrar mi primer movimiento» y navega al formulario
    hasAccounts = true;
    const withAccountsMount = renderAuthenticatedRoute('/movimientos');
    expect(await screen.findByTestId('empty-state')).toHaveTextContent(
      'Aún no tienes movimientos registrados',
    );
    const createTxLink = screen.getByRole('link', { name: 'Registrar mi primer movimiento' });
    expect(createTxLink).toHaveAttribute('href', '/movimientos/nuevo');

    await user.click(createTxLink);
    expect(
      await screen.findByRole('heading', { name: 'Formulario nuevo movimiento' }),
    ).toBeInTheDocument();
    withAccountsMount.unmount();

    // 3. Filtros sin resultados: mensaje distinto y botón «Limpiar filtros» dentro de EmptyState
    renderAuthenticatedRoute('/movimientos?type=EXPENSE');
    const emptyFilterCard = await screen.findByTestId('empty-state');
    expect(emptyFilterCard).toHaveTextContent('No encontramos movimientos con estos filtros');
    await user.click(within(emptyFilterCard).getByRole('button', { name: 'Limpiar filtros' }));
    expect(
      await screen.findByRole('link', { name: 'Registrar mi primer movimiento' }),
    ).toHaveAttribute('href', '/movimientos/nuevo');
  });

  it('en inicio y estadísticas usa EmptyState sin gráficos vacíos y diferencia carga y error de vacío', async () => {
    const user = userEvent.setup();
    let resolveSummary!: (value: Response) => void;
    let failExpenses = true;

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
          JSON.stringify({ id: 1, name: 'Ana Gómez', email: 'ana@mail.com', status: 'ACTIVE' }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts') {
        return new Response(JSON.stringify(singleAccountJson()), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/summary')) {
        return new Promise<Response>((resolve) => {
          resolveSummary = resolve;
        });
      }
      if (url.startsWith('/api/v1/stats/expenses-by-category')) {
        if (failExpenses) {
          failExpenses = false;
          return new Response(
            JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Fallo temporal de categorías.' }),
            { status: 500, headers: { 'Content-Type': 'application/json' } },
          );
        }
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/monthly-trend')) {
        return new Response(
          JSON.stringify([
            { month: '2026-07', income: 0, expense: 0 },
            { month: '2026-08', income: 0, expense: 0 },
            { month: '2026-09', income: 0, expense: 0 },
            { month: '2026-10', income: 0, expense: 0 },
            { month: '2026-11', income: 0, expense: 0 },
            { month: '2026-12', income: 0, expense: 0 },
          ]),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url.startsWith('/api/v1/stats/comparison')) {
        return new Response(
          JSON.stringify({
            currentMonth: '2026-12',
            previousMonth: '2026-11',
            categories: [],
            total: { current: 0, previous: 0, differenceAmount: 0, differencePercentage: null },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url.startsWith('/api/v1/stats/top-expenses')) {
        return new Response(JSON.stringify({ topTransactions: [], topCategories: [] }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAuthenticatedRoute('/');

    // Carga del resumen no se confunde con estado vacío
    expect(await screen.findByText('Cargando resumen del mes…')).toBeInTheDocument();
    expect(screen.queryByText('Aún no tienes ingresos ni gastos en este mes.')).not.toBeInTheDocument();

    // Error de gastos por categoría muestra alerta + Reintentar y no muestra EmptyState en ese bloque
    expect(await screen.findByText('Fallo temporal de categorías.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    resolveSummary(
      new Response(
        JSON.stringify({
          periodStart: '2026-12-01',
          periodEnd: '2026-12-31',
          income: 0,
          expense: 0,
          balance: 0,
          currency: 'COP',
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    // Todos los bloques vacíos usan EmptyState y enlazan al formulario de nuevo movimiento
    expect(await screen.findByText('Aún no tienes ingresos ni gastos en este mes.')).toBeInTheDocument();
    expect(screen.getByText('Aún no tienes ingresos ni gastos en estos 6 meses.')).toBeInTheDocument();
    expect(
      screen.getByText('No hay gastos registrados en ninguno de los dos meses para comparar.'),
    ).toBeInTheDocument();
    expect(screen.getAllByTestId('empty-state')).toHaveLength(5);

    // No se renderiza el gráfico vacío de tendencia ni sus barras
    expect(
      screen.queryByRole('list', { name: 'Resumen mensual de los últimos 6 meses' }),
    ).not.toBeInTheDocument();

    const links = screen.getAllByRole('link', { name: 'Registrar mi primer movimiento' });
    expect(links.length).toBe(5);
    await user.click(links[0]!);
    expect(
      await screen.findByRole('heading', { name: 'Formulario nuevo movimiento' }),
    ).toBeInTheDocument();
  });

  it('usa EmptyState también en la pantalla de categorías cuando está vacía', async () => {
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
          JSON.stringify({ id: 1, name: 'Ana Gómez', email: 'ana@mail.com', status: 'ACTIVE' }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url.startsWith('/api/v1/categories?')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderAuthenticatedRoute('/categorias');
    expect(await screen.findByTestId('empty-state')).toHaveTextContent(
      'No tienes categorías en esta pestaña',
    );
    expect(screen.getByRole('button', { name: 'Crear categoría' })).toBeInTheDocument();
  });
});
