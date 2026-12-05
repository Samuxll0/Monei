import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { TransactionDetailPage } from './TransactionDetailPage';
import { TransactionsPage } from './TransactionsPage';
import { type PagedTransactionsResponse, type TransactionItem } from './transactionsApi';

function LocationDisplay() {
  const location = useLocation();
  return <div data-testid="current-url">{`${location.pathname}${location.search}`}</div>;
}

function makeTx(overrides: Partial<TransactionItem> & { id: number }): TransactionItem {
  return {
    type: 'EXPENSE',
    accountId: 10,
    accountName: 'Efectivo',
    accountBalance: 85000,
    accountArchived: false,
    toAccountId: null,
    toAccountName: null,
    toAccountBalance: null,
    toAccountArchived: null,
    categoryId: 101,
    categoryName: 'Restaurantes',
    categoryColor: '#F97316',
    categoryIcon: 'utensils',
    categoryParentId: 1,
    categoryParentName: 'Alimentación',
    amount: 42000,
    currency: 'COP',
    occurredOn: '2026-04-15',
    note: 'Almuerzo cliente',
    source: 'APP',
    tags: [{ id: 1, name: 'trabajo' }],
    createdAt: '2026-04-15T12:00:00Z',
    ...overrides,
  };
}

function renderAt(initialEntry: string) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route
                path="/movimientos"
                element={
                  <>
                    <TransactionsPage />
                    <LocationDisplay />
                  </>
                }
              />
              <Route
                path="/movimientos/:id"
                element={
                  <>
                    <TransactionDetailPage />
                    <LocationDisplay />
                  </>
                }
              />
              <Route
                path="/movimientos/:id/editar"
                element={
                  <>
                    <h1>Formulario de edición</h1>
                    <LocationDisplay />
                  </>
                }
              />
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

describe('Detalle de movimiento (HU-6.4)', () => {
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

  it('renderiza el detalle completo de gasto con subcategoría, ingreso y transferencia archivada con todos los orígenes', async () => {
    mockAuthenticatedFetch((url) => {
      if (url === '/api/v1/transactions/42') {
        return new Response(
          JSON.stringify(
            makeTx({
              id: 42,
              source: 'WHATSAPP',
              tags: [
                { id: 1, name: 'trabajo' },
                { id: 2, name: 'almuerzo' },
              ],
            }),
          ),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/transactions/43') {
        return new Response(
          JSON.stringify(
            makeTx({
              id: 43,
              type: 'INCOME',
              categoryId: 2,
              categoryName: 'Salario',
              categoryColor: '#10B981',
              categoryIcon: 'briefcase',
              categoryParentId: null,
              categoryParentName: null,
              amount: 1500000,
              note: 'Pago quincena',
              source: 'RECURRING',
              tags: [],
            }),
          ),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/transactions/44') {
        return new Response(
          JSON.stringify(
            makeTx({
              id: 44,
              type: 'TRANSFER',
              accountId: 10,
              accountName: 'Billetera Vieja',
              accountArchived: true,
              toAccountId: 20,
              toAccountName: 'Banco Principal',
              toAccountArchived: false,
              categoryId: null,
              categoryName: null,
              categoryColor: null,
              categoryIcon: null,
              categoryParentId: null,
              categoryParentName: null,
              amount: 200000,
              note: 'Traslado ahorro',
              source: 'IMPORT',
              tags: [],
            }),
          ),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    const first = renderAt('/movimientos/42');
    expect(await screen.findByText('Alimentación › Restaurantes')).toBeInTheDocument();
    expect(screen.getByText('Detalle del movimiento')).toBeInTheDocument();
    expect(screen.getByText('Almuerzo cliente')).toBeInTheDocument();
    expect(screen.getByText('#trabajo')).toBeInTheDocument();
    expect(screen.getByText('#almuerzo')).toBeInTheDocument();
    expect(screen.getByText('WhatsApp')).toBeInTheDocument();
    expect(screen.getByText(/-.*42\.000/)).toBeInTheDocument();
    first.unmount();

    const second = renderAt('/movimientos/43');
    expect(await screen.findByText('Salario')).toBeInTheDocument();
    expect(screen.getByText('Recurrente')).toBeInTheDocument();
    expect(screen.getByText(/\+.*1\.500\.000/)).toBeInTheDocument();
    second.unmount();

    renderAt('/movimientos/44');
    expect(await screen.findByText('Billetera Vieja')).toBeInTheDocument();
    expect(screen.getByText('Archivada')).toBeInTheDocument();
    expect(screen.getByText('Banco Principal')).toBeInTheDocument();
    expect(screen.getByText('Importado')).toBeInTheDocument();
    expect(screen.getByText('Cuenta origen')).toBeInTheDocument();
    expect(screen.getByText('Cuenta destino')).toBeInTheDocument();
  });

  it('muestra "Movimiento no encontrado" ante 404 o id inválido sin error técnico', async () => {
    mockAuthenticatedFetch((url) => {
      if (url === '/api/v1/transactions/999') {
        return new Response(
          JSON.stringify({ code: 'NOT_FOUND', message: 'Movimiento no encontrado.', details: [] }),
          { status: 404, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    const first = renderAt('/movimientos/999');
    expect(await screen.findByText('Movimiento no encontrado')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Volver a movimientos' })).toHaveAttribute(
      'href',
      '/movimientos',
    );
    first.unmount();

    renderAt('/movimientos/no-numerico');
    expect(await screen.findByText('Movimiento no encontrado')).toBeInTheDocument();
  });

  it('permite navegar a Editar, eliminar con confirmación y volver conservando filtros y búsqueda', async () => {
    const user = userEvent.setup();
    let deleted = false;
    const item = makeTx({
      id: 77,
      note: 'Café reunión',
      tags: [{ id: 1, name: 'cafe' }],
    });

    mockAuthenticatedFetch((url, init) => {
      const method = init?.method ?? 'GET';
      if (url.startsWith('/api/v1/transactions?') && method === 'GET') {
        const body: PagedTransactionsResponse = {
          content: deleted ? [] : [item],
          page: 0,
          size: 20,
          totalElements: deleted ? 0 : 1,
          hasNext: false,
          totals: { income: 0, expense: deleted ? 0 : 42000, net: deleted ? 0 : -42000 },
        };
        return new Response(JSON.stringify(body), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions/77' && method === 'GET') {
        return new Response(JSON.stringify(item), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/transactions/77' && method === 'DELETE') {
        deleted = true;
        return new Response(null, { status: 204 });
      }
      if (url.startsWith('/api/v1/accounts') || url.startsWith('/api/v1/categories')) {
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    renderAt('/movimientos?type=EXPENSE&q=cafe');

    // Abrir detalle desde el listado filtrado y buscado
    const detailLink = await screen.findByRole('link', { name: 'Restaurantes' });
    await user.click(detailLink);

    expect(await screen.findByText('Detalle del movimiento')).toBeInTheDocument();
    expect(screen.getByTestId('current-url').textContent).toBe('/movimientos/77');

    // Enlace Editar apunta a /movimientos/77/editar
    const editLink = screen.getByRole('link', { name: 'Editar' });
    expect(editLink).toHaveAttribute('href', '/movimientos/77/editar');

    // Volver al listado conserva filtros y búsqueda
    await user.click(screen.getByRole('link', { name: '← Volver a movimientos' }));
    await waitFor(() => {
      expect(screen.getByTestId('current-url').textContent).toBe('/movimientos?type=EXPENSE&q=cafe');
    });

    // Abrir de nuevo y eliminar desde el detalle
    await user.click(await screen.findByRole('link', { name: 'Restaurantes' }));
    await user.click(await screen.findByRole('button', { name: 'Eliminar' }));

    const dialog = screen.getByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Eliminar' }));

    expect(await screen.findByText('Movimiento eliminado correctamente.')).toBeInTheDocument();
    expect(screen.getByTestId('current-url').textContent).toBe('/movimientos?type=EXPENSE&q=cafe');
  });
});
