import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ExpensesByCategorySection } from './ExpensesByCategorySection';

function TransactionsRouteEcho() {
  const location = useLocation();
  return (
    <div data-testid="transactions-destination">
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
              <ExpensesByCategorySection
                month={month}
                periodStart={periodStart}
                periodEnd={periodEnd}
                currency="COP"
              />
            }
          />
          <Route path="/movimientos" element={<TransactionsRouteEcho />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('ExpensesByCategorySection (HU-7.2)', () => {
  const originalResizeObserver = globalThis.ResizeObserver;

  beforeEach(() => {
    globalThis.ResizeObserver = class ResizeObserver {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  });

  afterEach(() => {
    globalThis.ResizeObserver = originalResizeObserver;
    vi.restoreAllMocks();
  });

  it('renderiza categorías con color, monto, porcentaje y navega al tocar una categoría o Resto', async () => {
    const user = userEvent.setup();
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify([
          {
            categoryId: 12,
            categoryIds: [12],
            name: 'Alimentación',
            color: '#F97316',
            amount: 150000,
            percentage: 75.0,
          },
          {
            categoryId: null,
            categoryIds: [18, 21],
            name: 'Resto',
            color: '#64748B',
            amount: 50000,
            percentage: 25.0,
          },
        ]),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection();

    const foodLink = await screen.findByRole('link', { name: /Alimentación/ });
    const restoLink = screen.getByRole('link', { name: /Resto/ });

    expect(foodLink).toHaveTextContent(/150\.000/);
    expect(foodLink).toHaveTextContent('75,0 %');
    expect(restoLink).toHaveTextContent(/50\.000/);
    expect(restoLink).toHaveTextContent('25,0 %');

    const colorDot = foodLink.querySelector('span[style]');
    expect(colorDot).toHaveStyle({ backgroundColor: 'rgb(249, 115, 22)' });

    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/expenses-by-category?month=2026-12',
      expect.objectContaining({ credentials: 'same-origin' }),
    );

    await user.click(foodLink);

    const destination = await screen.findByTestId('transactions-destination');
    const urlAfterFood = new URL(destination.textContent ?? '', 'https://monei.test');
    expect(urlAfterFood.pathname).toBe('/movimientos');
    expect(urlAfterFood.searchParams.get('categoryIds')).toBe('12');
    expect(urlAfterFood.searchParams.get('from')).toBe('2026-12-01');
    expect(urlAfterFood.searchParams.get('to')).toBe('2026-12-31');
  });

  it('navega con todas las categorías agrupadas al tocar la fila Resto', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify([
          {
            categoryId: null,
            categoryIds: [18, 21],
            name: 'Resto',
            color: '#64748B',
            amount: 50000,
            percentage: 100.0,
          },
        ]),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-11', '2026-11-01', '2026-11-30');

    const restoLink = await screen.findByRole('link', { name: /Resto/ });
    await user.click(restoLink);

    const destination = await screen.findByTestId('transactions-destination');
    const urlAfterResto = new URL(destination.textContent ?? '', 'https://monei.test');
    expect(urlAfterResto.pathname).toBe('/movimientos');
    expect(urlAfterResto.searchParams.get('categoryIds')).toBe('18,21');
    expect(urlAfterResto.searchParams.get('from')).toBe('2026-11-01');
    expect(urlAfterResto.searchParams.get('to')).toBe('2026-11-30');
  });

  it('muestra estado vacío amigable cuando no hay gastos en el período', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify([]), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    renderSection();

    expect(
      await screen.findByText('No hay gastos registrados en este período.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });

  it('muestra error en español cuando falla el endpoint y permite reintentar', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Error consultando categorías.' }),
          { status: 500, headers: { 'Content-Type': 'application/json' } },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify([
            {
              categoryId: 5,
              categoryIds: [5],
              name: 'Transporte',
              color: '#3B82F6',
              amount: 40000,
              percentage: 100.0,
            },
          ]),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        ),
      );

    renderSection();

    expect(await screen.findByText('Error consultando categorías.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    await waitFor(() => {
      expect(screen.getByRole('link', { name: /Transporte/ })).toBeInTheDocument();
    });
  });
});
