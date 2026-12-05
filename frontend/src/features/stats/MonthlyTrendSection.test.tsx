import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MonthlyTrendSection } from './MonthlyTrendSection';

function renderSection(month = '2026-12') {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MonthlyTrendSection month={month} currency="COP" />
    </QueryClientProvider>,
  );
}

describe('MonthlyTrendSection (HU-7.3)', () => {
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

  it('renderiza los últimos 6 meses con datos y huecos en cero', async () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify([
          { month: '2026-07', income: 500000, expense: 200000 },
          { month: '2026-08', income: 0, expense: 0 },
          { month: '2026-09', income: 350000, expense: 150000 },
          { month: '2026-10', income: 0, expense: 80000 },
          { month: '2026-11', income: 400000, expense: 0 },
          { month: '2026-12', income: 620000, expense: 310000 },
        ]),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-12');

    const summaryList = await screen.findByRole('list', {
      name: 'Resumen mensual de los últimos 6 meses',
    });
    const items = within(summaryList).getAllByRole('listitem');
    expect(items).toHaveLength(6);
    expect(items[0]).toHaveTextContent(/Jul \(Julio de 2026\): Ingresos .*500\.000, Gastos .*200\.000/);
    expect(items[1]).toHaveTextContent(/Ago \(Agosto de 2026\): Ingresos .*0, Gastos .*0/);
    expect(items[3]).toHaveTextContent(/Oct \(Octubre de 2026\): Ingresos .*0, Gastos .*80\.000/);
    expect(items[5]).toHaveTextContent(/Dic \(Diciembre de 2026\): Ingresos .*620\.000, Gastos .*310\.000/);

    expect(screen.getByText('Ingresos')).toBeInTheDocument();
    expect(screen.getByText('Gastos')).toBeInTheDocument();
    expect(
      screen.queryByText(/Aún no tienes ingresos ni gastos en estos 6 meses/),
    ).not.toBeInTheDocument();

    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/monthly-trend?month=2026-12',
      expect.objectContaining({ credentials: 'same-origin' }),
    );
  });

  it('renderiza los 6 meses en cero con aviso informativo cuando no hay movimientos', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify([
          { month: '2026-07', income: 0, expense: 0 },
          { month: '2026-08', income: 0, expense: 0 },
          { month: '2026-09', income: 0, expense: 0 },
          { month: '2026-10', income: 0, expense: 0 },
          { month: '2026-11', income: 0, expense: 0 },
          { month: '2026-12', income: 0, expense: 0 },
        ]),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-12');

    const summaryList = await screen.findByRole('list', {
      name: 'Resumen mensual de los últimos 6 meses',
    });
    const items = within(summaryList).getAllByRole('listitem');
    expect(items).toHaveLength(6);
    for (const item of items) {
      expect(item).toHaveTextContent(/Ingresos .*0, Gastos .*0/);
    }
    expect(
      screen.getByText(
        'Aún no tienes ingresos ni gastos en estos 6 meses. Cuando registres movimientos, verás tu tendencia aquí.',
      ),
    ).toBeInTheDocument();
  });

  it('muestra correctamente etiquetas abreviadas en cruce de año', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify([
          { month: '2025-09', income: 100000, expense: 50000 },
          { month: '2025-10', income: 100000, expense: 50000 },
          { month: '2025-11', income: 100000, expense: 50000 },
          { month: '2025-12', income: 100000, expense: 50000 },
          { month: '2026-01', income: 100000, expense: 50000 },
          { month: '2026-02', income: 100000, expense: 50000 },
        ]),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-02');

    const summaryList = await screen.findByRole('list', {
      name: 'Resumen mensual de los últimos 6 meses',
    });
    const items = within(summaryList).getAllByRole('listitem');
    expect(items.map((item) => item.textContent?.slice(0, 3))).toEqual([
      'Sep',
      'Oct',
      'Nov',
      'Dic',
      'Ene',
      'Feb',
    ]);
  });

  it('muestra estado de carga y error en español con reintento exitoso', async () => {
    const user = userEvent.setup();
    let resolveFirst!: (value: Response) => void;
    const pendingFirst = new Promise<Response>((resolve) => {
      resolveFirst = resolve;
    });

    vi.spyOn(globalThis, 'fetch')
      .mockReturnValueOnce(pendingFirst)
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify([
            { month: '2026-07', income: 120000, expense: 40000 },
            { month: '2026-08', income: 0, expense: 0 },
            { month: '2026-09', income: 0, expense: 0 },
            { month: '2026-10', income: 0, expense: 0 },
            { month: '2026-11', income: 0, expense: 0 },
            { month: '2026-12', income: 0, expense: 0 },
          ]),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        ),
      );

    renderSection('2026-12');

    expect(screen.getByText('Cargando tendencia de los últimos 6 meses…')).toBeInTheDocument();

    resolveFirst(
      new Response(
        JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Error consultando tendencia.' }),
        { status: 500, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    expect(await screen.findByText('Error consultando tendencia.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    await waitFor(() => {
      expect(
        screen.getByRole('list', { name: 'Resumen mensual de los últimos 6 meses' }),
      ).toBeInTheDocument();
    });
  });
});
