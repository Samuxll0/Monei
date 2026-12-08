import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { HomeSummaryPage } from './HomeSummaryPage';
import { formatMonthLabel } from './statsApi';

function renderHomeSummaryPage() {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: {
        retry: false,
      },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <HomeSummaryPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

function buildEmptyTrendResponse(endMonth = '2026-12') {
  const [yearStr, monthStr] = endMonth.split('-');
  const year = Number(yearStr);
  const month = Number(monthStr);
  const items = [];
  for (let offset = 5; offset >= 0; offset--) {
    const date = new Date(Date.UTC(year, month - 1 - offset, 1));
    const ym = `${date.getUTCFullYear()}-${String(date.getUTCMonth() + 1).padStart(2, '0')}`;
    items.push({ month: ym, income: 0, expense: 0 });
  }
  return new Response(JSON.stringify(items), {
    status: 200,
    headers: { 'Content-Type': 'application/json' },
  });
}

function buildEmptyComparisonResponse(currentMonth = '2026-12') {
  const [yearStr, monthStr] = currentMonth.split('-');
  const year = Number(yearStr);
  const month = Number(monthStr);
  const prevDate = new Date(Date.UTC(year, month - 2, 1));
  const previousMonth = `${prevDate.getUTCFullYear()}-${String(prevDate.getUTCMonth() + 1).padStart(2, '0')}`;
  return new Response(
    JSON.stringify({
      currentMonth,
      previousMonth,
      categories: [],
      total: {
        current: 0,
        previous: 0,
        differenceAmount: 0,
        differencePercentage: null,
      },
    }),
    { status: 200, headers: { 'Content-Type': 'application/json' } },
  );
}

function buildEmptyTopExpensesResponse() {
  return new Response(
    JSON.stringify({
      topTransactions: [],
      topCategories: [],
    }),
    { status: 200, headers: { 'Content-Type': 'application/json' } },
  );
}

function buildSingleAccountResponse() {
  return new Response(
    JSON.stringify({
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
    }),
    { status: 200, headers: { 'Content-Type': 'application/json' } },
  );
}

describe('HomeSummaryPage (HU-7.1)', () => {
  const originalResizeObserver = globalThis.ResizeObserver;

  beforeEach(() => {
    globalThis.ResizeObserver = class ResizeObserver {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
    vi.useFakeTimers({ shouldAdvanceTime: true });
    vi.setSystemTime(new Date('2026-12-15T15:00:00Z'));
  });

  afterEach(() => {
    globalThis.ResizeObserver = originalResizeObserver;
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('muestra estado de carga, resumen del mes actual y deshabilita mes siguiente', async () => {
    let resolveFetch!: (value: Response) => void;
    const pendingFetch = new Promise<Response>((resolve) => {
      resolveFetch = resolve;
    });

    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/accounts') {
        return buildSingleAccountResponse();
      }
      if (url.startsWith('/api/v1/stats/expenses-by-category')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/monthly-trend')) {
        return buildEmptyTrendResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/comparison')) {
        return buildEmptyComparisonResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/top-expenses')) {
        return buildEmptyTopExpensesResponse();
      }
      return pendingFetch;
    });

    renderHomeSummaryPage();

    expect(screen.getByText('Cargando resumen del mes…')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Mes siguiente' })).toBeDisabled();

    resolveFetch(
      new Response(
        JSON.stringify({
          periodStart: '2026-12-01',
          periodEnd: '2026-12-31',
          income: 350000,
          expense: 120000,
          balance: 230000,
          currency: 'COP',
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    const balanceCard = await screen.findByLabelText('Balance del mes');
    const incomeCard = screen.getByLabelText('Ingresos del mes');
    const expenseCard = screen.getByLabelText('Gastos del mes');

    expect(within(balanceCard).getByText('Balance positivo')).toBeInTheDocument();
    expect(within(balanceCard).getByText(/230\.000/)).toBeInTheDocument();
    expect(within(incomeCard).getByText(/\+.*350\.000/)).toBeInTheDocument();
    expect(within(expenseCard).getByText(/-.*120\.000/)).toBeInTheDocument();
    expect(screen.getByText(formatMonthLabel('2026-12'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Mes siguiente' })).toBeDisabled();

    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/summary?month=2026-12',
      expect.objectContaining({ credentials: 'same-origin' }),
    );

    const listLink = screen.getByRole('link', { name: 'Ver movimientos de este mes' });
    expect(listLink).toHaveAttribute('href', '/movimientos?from=2026-12-01&to=2026-12-31');
  });

  it('permite cambiar de mes con flechas y maneja cruce de año sin avanzar al futuro', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    vi.setSystemTime(new Date('2026-01-10T15:00:00Z'));

    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/accounts') {
        return buildSingleAccountResponse();
      }
      if (url.startsWith('/api/v1/stats/expenses-by-category')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/monthly-trend')) {
        const endMonth = url.includes('month=2025-12') ? '2025-12' : '2026-01';
        return buildEmptyTrendResponse(endMonth);
      }
      if (url.startsWith('/api/v1/stats/comparison')) {
        const currentMonth = url.includes('month=2025-12') ? '2025-12' : '2026-01';
        return buildEmptyComparisonResponse(currentMonth);
      }
      if (url.startsWith('/api/v1/stats/top-expenses')) {
        return buildEmptyTopExpensesResponse();
      }
      if (url.includes('month=2026-01')) {
        return new Response(
          JSON.stringify({
            periodStart: '2026-01-01',
            periodEnd: '2026-01-31',
            income: 200000,
            expense: 50000,
            balance: 150000,
            currency: 'COP',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url.includes('month=2025-12')) {
        return new Response(
          JSON.stringify({
            periodStart: '2025-12-01',
            periodEnd: '2025-12-31',
            income: 400000,
            expense: 180000,
            balance: 220000,
            currency: 'COP',
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderHomeSummaryPage();

    expect(await screen.findByText(/150\.000/)).toBeInTheDocument();
    expect(screen.getByText(formatMonthLabel('2026-01'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Mes siguiente' })).toBeDisabled();

    await user.click(screen.getByRole('button', { name: 'Mes anterior' }));

    expect(await screen.findByText(/220\.000/)).toBeInTheDocument();
    expect(screen.getByText(formatMonthLabel('2025-12'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Mes siguiente' })).toBeEnabled();

    await user.click(screen.getByRole('button', { name: 'Mes siguiente' }));

    expect(await screen.findByText(/150\.000/)).toBeInTheDocument();
    expect(screen.getByText(formatMonthLabel('2026-01'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Mes siguiente' })).toBeDisabled();
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/summary?month=2025-12',
      expect.any(Object),
    );
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/monthly-trend?month=2025-12',
      expect.any(Object),
    );
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/comparison?month=2025-12',
      expect.any(Object),
    );
    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/top-expenses?month=2025-12',
      expect.any(Object),
    );
  });

  it('muestra ceros y aviso amigable cuando el mes no tiene movimientos', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/accounts') {
        return buildSingleAccountResponse();
      }
      if (url.startsWith('/api/v1/stats/expenses-by-category')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/monthly-trend')) {
        return buildEmptyTrendResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/comparison')) {
        return buildEmptyComparisonResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/top-expenses')) {
        return buildEmptyTopExpensesResponse();
      }
      return new Response(
        JSON.stringify({
          periodStart: '2026-12-01',
          periodEnd: '2026-12-31',
          income: 0,
          expense: 0,
          balance: 0,
          currency: 'COP',
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    });

    renderHomeSummaryPage();

    const balanceCard = await screen.findByLabelText('Balance del mes');
    expect(within(balanceCard).getByText('Sin diferencia')).toBeInTheDocument();
    expect(within(balanceCard).getByText(/0/)).toBeInTheDocument();
    expect(
      screen.getByText('Aún no tienes ingresos ni gastos en este mes.'),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: 'Registrar mi primer movimiento' })[0]).toHaveAttribute(
      'href',
      '/movimientos/nuevo',
    );
  });

  it('muestra balance negativo con tono visual e indicador textual', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/accounts') {
        return buildSingleAccountResponse();
      }
      if (url.startsWith('/api/v1/stats/expenses-by-category')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/monthly-trend')) {
        return buildEmptyTrendResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/comparison')) {
        return buildEmptyComparisonResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/top-expenses')) {
        return buildEmptyTopExpensesResponse();
      }
      return new Response(
        JSON.stringify({
          periodStart: '2026-12-01',
          periodEnd: '2026-12-31',
          income: 50000,
          expense: 125000,
          balance: -75000,
          currency: 'COP',
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    });

    renderHomeSummaryPage();

    const balanceCard = await screen.findByLabelText('Balance del mes');
    expect(within(balanceCard).getByText('Balance negativo')).toBeInTheDocument();
    const balanceAmount = within(balanceCard).getByText(/-.*75\.000/);
    expect(balanceAmount).toHaveClass('monei-tone-expense');
  });

  it('muestra error en español cuando falla la API y permite reintentar', async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    let summaryCalls = 0;
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/accounts') {
        return buildSingleAccountResponse();
      }
      if (url.startsWith('/api/v1/stats/expenses-by-category')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/monthly-trend')) {
        return buildEmptyTrendResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/comparison')) {
        return buildEmptyComparisonResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/top-expenses')) {
        return buildEmptyTopExpensesResponse();
      }
      summaryCalls += 1;
      if (summaryCalls === 1) {
        return new Response(
          JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Error temporal del servidor.' }),
          { status: 500, headers: { 'Content-Type': 'application/json' } },
        );
      }
      return new Response(
        JSON.stringify({
          periodStart: '2026-12-01',
          periodEnd: '2026-12-31',
          income: 100000,
          expense: 40000,
          balance: 60000,
          currency: 'COP',
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    });

    renderHomeSummaryPage();

    expect(await screen.findByText('No pudimos cargar tu resumen')).toBeInTheDocument();
    expect(screen.getByText('Error temporal del servidor.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    await waitFor(() => {
      expect(screen.getByLabelText('Balance del mes')).toBeInTheDocument();
    });
    expect(screen.getByText(/60\.000/)).toBeInTheDocument();
  });

  it('muestra el rango real del período cuando empieza en día distinto de 1 (HU-8.2)', async () => {
    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/accounts') {
        return buildSingleAccountResponse();
      }
      if (url.startsWith('/api/v1/stats/expenses-by-category')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/stats/monthly-trend')) {
        return buildEmptyTrendResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/comparison')) {
        return buildEmptyComparisonResponse('2026-12');
      }
      if (url.startsWith('/api/v1/stats/top-expenses')) {
        return buildEmptyTopExpensesResponse();
      }
      return new Response(
        JSON.stringify({
          periodStart: '2026-12-15',
          periodEnd: '2027-01-14',
          income: 300000,
          expense: 100000,
          balance: 200000,
          currency: 'COP',
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    });

    renderHomeSummaryPage();

    expect(await screen.findByText('15 dic – 14 ene')).toBeInTheDocument();
    const listLink = screen.getByRole('link', { name: 'Ver movimientos de este mes' });
    expect(listLink).toHaveAttribute('href', '/movimientos?from=2026-12-15&to=2027-01-14');
  });
});
