import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { TopExpensesSection } from './TopExpensesSection';

function DestinationEcho({ testId }: { testId: string }) {
  const location = useLocation();
  return (
    <div data-testid={testId}>
      {location.pathname}
      {location.search}
    </div>
  );
}

function renderSection(month = '2026-12', periodStart = '2026-12-01', periodEnd = '2026-12-31') {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/']}>
        <Routes>
          <Route
            path="/"
            element={
              <TopExpensesSection
                month={month}
                periodStart={periodStart}
                periodEnd={periodEnd}
                currency="COP"
              />
            }
          />
          <Route
            path="/movimientos/:id"
            element={<DestinationEcho testId="detail-destination" />}
          />
          <Route
            path="/movimientos"
            element={<DestinationEcho testId="transactions-destination" />}
          />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('TopExpensesSection (HU-7.5)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renderiza top 5 gastos y categorías, y navega al detalle del movimiento', async () => {
    const user = userEvent.setup();
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          topTransactions: [
            {
              id: 501,
              amount: 600000,
              currency: 'COP',
              occurredOn: '2026-12-01',
              note: 'Arriendo diciembre',
              categoryId: 10,
              categoryName: 'Vivienda',
              categoryColor: '#EF4444',
              categoryIcon: 'home',
              categoryParentName: null,
              accountId: 1,
              accountName: 'Banco',
            },
            {
              id: 502,
              amount: 250000,
              currency: 'COP',
              occurredOn: '2026-12-10',
              note: null,
              categoryId: 12,
              categoryName: 'Restaurantes',
              categoryColor: '#F97316',
              categoryIcon: 'utensils',
              categoryParentName: 'Alimentación',
              accountId: 2,
              accountName: 'Efectivo',
            },
            {
              id: 503,
              amount: 120000,
              currency: 'COP',
              occurredOn: '2026-12-14',
              note: 'Gasolina',
              categoryId: 13,
              categoryName: 'Transporte',
              categoryColor: '#3B82F6',
              categoryIcon: 'car',
              categoryParentName: null,
              accountId: 2,
              accountName: 'Efectivo',
            },
            {
              id: 504,
              amount: 90000,
              currency: 'COP',
              occurredOn: '2026-12-18',
              note: 'Farmacia',
              categoryId: 14,
              categoryName: 'Salud',
              categoryColor: '#10B981',
              categoryIcon: 'heart-pulse',
              categoryParentName: null,
              accountId: 1,
              accountName: 'Banco',
            },
            {
              id: 505,
              amount: 60000,
              currency: 'COP',
              occurredOn: '2026-12-20',
              note: 'Cine',
              categoryId: 15,
              categoryName: 'Ocio',
              categoryColor: '#8B5CF6',
              categoryIcon: 'film',
              categoryParentName: null,
              accountId: 2,
              accountName: 'Efectivo',
            },
          ],
          topCategories: [
            {
              categoryId: 10,
              name: 'Vivienda',
              color: '#EF4444',
              icon: 'home',
              amount: 600000,
              transactionCount: 1,
            },
            {
              categoryId: 11,
              name: 'Alimentación',
              color: '#F97316',
              icon: 'utensils',
              amount: 320000,
              transactionCount: 3,
            },
            {
              categoryId: 13,
              name: 'Transporte',
              color: '#3B82F6',
              icon: 'car',
              amount: 120000,
              transactionCount: 1,
            },
            {
              categoryId: 14,
              name: 'Salud',
              color: '#10B981',
              icon: 'heart-pulse',
              amount: 90000,
              transactionCount: 1,
            },
            {
              categoryId: 15,
              name: 'Ocio',
              color: '#8B5CF6',
              icon: 'film',
              amount: 60000,
              transactionCount: 2,
            },
          ],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection();

    expect(screen.getByText('Cargando mayores gastos…')).toBeInTheDocument();

    const txList = await screen.findByRole('list', { name: 'Mayores gastos individuales' });
    const catList = screen.getByRole('list', { name: 'Categorías con más gasto' });

    const txLinks = within(txList).getAllByRole('link');
    const catLinks = within(catList).getAllByRole('link');
    expect(txLinks).toHaveLength(5);
    expect(catLinks).toHaveLength(5);

    expect(txLinks[0]).toHaveTextContent('Arriendo diciembre');
    expect(txLinks[0]).toHaveTextContent(/600\.000/);
    expect(txLinks[0]).toHaveTextContent('01/12/2026');
    expect(txLinks[1]).toHaveTextContent('Alimentación › Restaurantes');
    expect(txLinks[1]).toHaveTextContent(/250\.000/);

    expect(catLinks[0]).toHaveTextContent('Vivienda');
    expect(catLinks[0]).toHaveTextContent('1 gasto');
    expect(catLinks[1]).toHaveTextContent('Alimentación');
    expect(catLinks[1]).toHaveTextContent('3 gastos');
    expect(catLinks[1]).toHaveTextContent(/320\.000/);

    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/top-expenses?month=2026-12',
      expect.objectContaining({ credentials: 'same-origin' }),
    );

    await user.click(txLinks[0]!);
    const detailDest = await screen.findByTestId('detail-destination');
    expect(detailDest.textContent).toBe('/movimientos/501');
  });

  it('navega al listado filtrado manteniendo el período al tocar una categoría', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          topTransactions: [
            {
              id: 701,
              amount: 85000,
              currency: 'COP',
              occurredOn: '2026-11-15',
              note: 'Almuerzo',
              categoryId: 21,
              categoryName: 'Alimentación',
              categoryColor: '#F97316',
              categoryIcon: 'utensils',
              categoryParentName: null,
              accountId: 1,
              accountName: 'Efectivo',
            },
          ],
          topCategories: [
            {
              categoryId: 21,
              name: 'Alimentación',
              color: '#F97316',
              icon: 'utensils',
              amount: 85000,
              transactionCount: 1,
            },
          ],
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-11', '2026-11-01', '2026-11-30');

    const catList = await screen.findByRole('list', { name: 'Categorías con más gasto' });
    const catLinks = within(catList).getAllByRole('link');
    expect(catLinks).toHaveLength(1);

    await user.click(catLinks[0]!);

    const destination = await screen.findByTestId('transactions-destination');
    const url = new URL(destination.textContent ?? '', 'https://monei.test');
    expect(url.pathname).toBe('/movimientos');
    expect(url.searchParams.get('categoryIds')).toBe('21');
    expect(url.searchParams.get('from')).toBe('2026-11-01');
    expect(url.searchParams.get('to')).toBe('2026-11-30');
  });

  it('muestra estado vacío cuando no hay gastos en el período', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({ topTransactions: [], topCategories: [] }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection();

    expect(
      await screen.findByText('No hay gastos registrados en este período.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });

  it('muestra error en español cuando falla la API y permite reintentar', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Error consultando mayores gastos.' }),
          { status: 500, headers: { 'Content-Type': 'application/json' } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            topTransactions: [
              {
                id: 99,
                amount: 40000,
                currency: 'COP',
                occurredOn: '2026-12-03',
                note: 'Taxi',
                categoryId: 5,
                categoryName: 'Transporte',
                categoryColor: '#3B82F6',
                categoryIcon: 'car',
                categoryParentName: null,
                accountId: 1,
                accountName: 'Efectivo',
              },
            ],
            topCategories: [
              {
                categoryId: 5,
                name: 'Transporte',
                color: '#3B82F6',
                icon: 'car',
                amount: 40000,
                transactionCount: 1,
              },
            ],
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        ),
      );

    renderSection();

    expect(await screen.findByText('Error consultando mayores gastos.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    await waitFor(() => {
      expect(screen.getByRole('list', { name: 'Mayores gastos individuales' })).toBeInTheDocument();
    });
    expect(screen.getByText('Taxi')).toBeInTheDocument();
  });
});
