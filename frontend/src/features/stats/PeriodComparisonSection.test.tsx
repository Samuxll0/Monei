import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { PeriodComparisonSection } from './PeriodComparisonSection';

function renderSection(month = '2026-12') {
  const queryClient = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
    },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PeriodComparisonSection month={month} currency="COP" />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('PeriodComparisonSection (HU-7.4)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renderiza categorías que suben, bajan, nuevas, desaparecen, sin cambio y la fila total sin depender solo del color', async () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          currentMonth: '2026-12',
          previousMonth: '2026-11',
          categories: [
            {
              categoryId: 1,
              name: 'Alimentación',
              color: '#F97316',
              current: 250000,
              previous: 200000,
              differenceAmount: 50000,
              differencePercentage: 25.0,
            },
            {
              categoryId: 2,
              name: 'Transporte',
              color: '#3B82F6',
              current: 150000,
              previous: 200000,
              differenceAmount: -50000,
              differencePercentage: -25.0,
            },
            {
              categoryId: 3,
              name: 'Suscripciones',
              color: '#8B5CF6',
              current: 100000,
              previous: 100000,
              differenceAmount: 0,
              differencePercentage: 0.0,
            },
            {
              categoryId: 4,
              name: 'Salud',
              color: '#10B981',
              current: 80000,
              previous: 0,
              differenceAmount: 80000,
              differencePercentage: null,
            },
            {
              categoryId: 5,
              name: 'Viajes',
              color: '#06B6D4',
              current: 0,
              previous: 60000,
              differenceAmount: -60000,
              differencePercentage: -100.0,
            },
          ],
          total: {
            current: 580000,
            previous: 560000,
            differenceAmount: 20000,
            differencePercentage: 3.6,
          },
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-12');

    const list = await screen.findByRole('list', { name: 'Comparativo por categoría' });
    const rows = within(list).getAllByRole('listitem');
    expect(rows).toHaveLength(5);

    // Sube
    expect(rows[0]).toHaveTextContent('Alimentación');
    expect(rows[0]).toHaveTextContent('↑ +25,0 %');
    expect(rows[0]).toHaveTextContent(/\+\$\s*50\.000/);

    // Baja (gastar menos = bueno)
    expect(rows[1]).toHaveTextContent('Transporte');
    expect(rows[1]).toHaveTextContent('↓ -25,0 %');
    expect(rows[1]).toHaveTextContent(/-\$\s*50\.000/);

    // Sin cambio
    expect(rows[2]).toHaveTextContent('Suscripciones');
    expect(rows[2]).toHaveTextContent('= 0,0 %');

    // Nueva (previous = 0 -> "Nueva", sin Infinity/NaN)
    expect(rows[3]).toHaveTextContent('Salud');
    expect(rows[3]).toHaveTextContent('↑ Nueva');
    expect(rows[3]).not.toHaveTextContent(/Infinity|NaN/i);

    // Desaparece (solo estuvo en el mes anterior)
    expect(rows[4]).toHaveTextContent('Viajes');
    expect(rows[4]).toHaveTextContent('↓ -100,0 %');
    expect(rows[4]).toHaveTextContent(/-\$\s*60\.000/);

    // Fila de total
    const totalRow = screen.getByLabelText('Total del comparativo');
    expect(totalRow).toHaveTextContent('Total del mes');
    expect(totalRow).toHaveTextContent('↑ +3,6 %');
    expect(totalRow).toHaveTextContent(/\+\$\s*20\.000/);
    expect(totalRow).toHaveTextContent(/580\.000/);
    expect(totalRow).toHaveTextContent(/560\.000/);

    expect(fetchSpy).toHaveBeenCalledWith(
      '/api/v1/stats/comparison?month=2026-12',
      expect.objectContaining({ credentials: 'same-origin' }),
    );
  });

  it('muestra la fila total sin error cuando el mes anterior total fue cero', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          currentMonth: '2026-12',
          previousMonth: '2026-11',
          categories: [
            {
              categoryId: 4,
              name: 'Salud',
              color: '#10B981',
              current: 45000,
              previous: 0,
              differenceAmount: 45000,
              differencePercentage: null,
            },
          ],
          total: {
            current: 45000,
            previous: 0,
            differenceAmount: 45000,
            differencePercentage: null,
          },
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-12');

    const totalRow = await screen.findByLabelText('Total del comparativo');
    expect(totalRow).toHaveTextContent('↑ Sin gastos previos');
    expect(totalRow).not.toHaveTextContent(/Infinity|NaN/i);
  });

  it('muestra estado vacío cuando no hay gastos en ninguno de los dos meses', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          currentMonth: '2026-12',
          previousMonth: '2026-11',
          categories: [],
          total: {
            current: 0,
            previous: 0,
            differenceAmount: 0,
            differencePercentage: null,
          },
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderSection('2026-12');

    expect(
      await screen.findByText(
        'No hay gastos registrados en ninguno de los dos meses para comparar.',
      ),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText('Total del comparativo')).not.toBeInTheDocument();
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
          JSON.stringify({
            currentMonth: '2026-12',
            previousMonth: '2026-11',
            categories: [
              {
                categoryId: 1,
                name: 'Comida',
                color: '#F97316',
                current: 100000,
                previous: 120000,
                differenceAmount: -20000,
                differencePercentage: -16.7,
              },
            ],
            total: {
              current: 100000,
              previous: 120000,
              differenceAmount: -20000,
              differencePercentage: -16.7,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        ),
      );

    renderSection('2026-12');

    expect(screen.getByText('Cargando comparativo mensual…')).toBeInTheDocument();

    resolveFirst(
      new Response(
        JSON.stringify({ code: 'INTERNAL_ERROR', message: 'Error consultando comparativo.' }),
        { status: 500, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    expect(await screen.findByText('Error consultando comparativo.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    await waitFor(() => {
      expect(screen.getByLabelText('Total del comparativo')).toBeInTheDocument();
    });
  });
});
