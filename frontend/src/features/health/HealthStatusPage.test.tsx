import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { HealthStatusPage } from './HealthStatusPage';

function renderHealthPage() {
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
        <HealthStatusPage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('HealthStatusPage', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('muestra el estado de carga y luego API conectada cuando /health responde UP', async () => {
    let resolveFetch!: (value: Response) => void;
    const pendingFetch = new Promise<Response>((resolve) => {
      resolveFetch = resolve;
    });

    vi.spyOn(globalThis, 'fetch').mockReturnValueOnce(pendingFetch);

    renderHealthPage();

    expect(screen.getByText('Conectando con la API…')).toBeInTheDocument();

    resolveFetch(
      new Response(JSON.stringify({ status: 'UP' }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    expect(await screen.findByText('API conectada')).toBeInTheDocument();
    expect(globalThis.fetch).toHaveBeenCalledWith(
      '/health',
      expect.objectContaining({ credentials: 'same-origin' }),
    );
  });

  it('muestra estado vacío/incompleto cuando /health responde sin status UP', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify({}), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    renderHealthPage();

    expect(await screen.findByText('No recibimos un estado válido de la API')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
  });

  it('muestra error en español cuando falla /health y permite reintentar', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(new Response('Error', { status: 503 }))
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ status: 'UP' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        }),
      );

    renderHealthPage();

    expect(await screen.findByText('No pudimos conectar con la API')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    await waitFor(() => {
      expect(screen.getByText('API conectada')).toBeInTheDocument();
    });
  });
});
