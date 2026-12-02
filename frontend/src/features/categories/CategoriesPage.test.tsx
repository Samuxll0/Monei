import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { type CategoryItem } from './categoriesApi';
import { CategoriesPage } from './CategoriesPage';

const EXPENSE_FIXTURES: CategoryItem[] = [
  {
    id: 1,
    name: 'Comida',
    type: 'EXPENSE',
    color: '#F97316',
    icon: 'utensils',
    parentId: null,
    isDefault: false,
  },
  {
    id: 2,
    name: 'Transporte',
    type: 'EXPENSE',
    color: '#3B82F6',
    icon: 'car',
    parentId: null,
    isDefault: false,
  },
  {
    id: 3,
    name: 'Otros',
    type: 'EXPENSE',
    color: '#64748B',
    icon: 'ellipsis',
    parentId: null,
    isDefault: true,
  },
];

const INCOME_FIXTURES: CategoryItem[] = [
  {
    id: 7,
    name: 'Salario',
    type: 'INCOME',
    color: '#10B981',
    icon: 'briefcase',
    parentId: null,
    isDefault: false,
  },
  {
    id: 8,
    name: 'Otros ingresos',
    type: 'INCOME',
    color: '#14B8A6',
    icon: 'wallet',
    parentId: null,
    isDefault: true,
  },
];

function renderCategoriesPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <MemoryRouter initialEntries={['/categorias']}>
          <Routes>
            <Route element={<RutaProtegida />}>
              <Route path="/categorias" element={<CategoriesPage />} />
            </Route>
            <Route path="/login" element={<h1>Inicia sesión</h1>} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

function mockAuthenticatedUserFetch(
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

describe('Categorías predeterminadas (HU-4.1)', () => {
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

  it('muestra estados de carga, error con reintento y estado vacío', async () => {
    const user = userEvent.setup();
    let resolveExpense!: (value: Response) => void;
    let attempts = 0;

    mockAuthenticatedUserFetch(async (url) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        attempts += 1;
        if (attempts === 1) {
          return new Promise<Response>((resolve) => {
            resolveExpense = resolve;
          });
        }
        return new Response(JSON.stringify([]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderCategoriesPage();

    expect(await screen.findByText('Cargando tus categorías…')).toBeInTheDocument();
    await waitFor(() => expect(resolveExpense).toBeTypeOf('function'));

    resolveExpense(new Response('Error interno', { status: 500 }));
    expect(await screen.findByText('No pudimos cargar tus categorías')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));
    expect(
      await screen.findByText('No tienes categorías en esta pestaña'),
    ).toBeInTheDocument();
  });

  it('renderiza pestañas Gastos e Ingresos con color, ícono y sin botones de edición o creación', async () => {
    const user = userEvent.setup();

    mockAuthenticatedUserFetch(async (url) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_FIXTURES), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=INCOME') {
        return new Response(JSON.stringify(INCOME_FIXTURES), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderCategoriesPage();

    const expenseTab = await screen.findByRole('tab', { name: 'Gastos' });
    const incomeTab = screen.getByRole('tab', { name: 'Ingresos' });
    expect(expenseTab).toHaveAttribute('aria-selected', 'true');
    expect(incomeTab).toHaveAttribute('aria-selected', 'false');

    const panel = screen.getByRole('tabpanel');
    expect(await within(panel).findByText('Comida')).toBeInTheDocument();
    expect(within(panel).getByText('Transporte')).toBeInTheDocument();
    expect(within(panel).getByText('Otros')).toBeInTheDocument();
    expect(within(panel).getByText('Protegida')).toBeInTheDocument();

    const colorBadge = within(panel).getByTestId('category-color-1');
    expect(colorBadge).toHaveStyle({ backgroundColor: 'rgb(249, 115, 22)' });
    expect(colorBadge.querySelector('svg')).not.toBeNull();

    // Fuera de alcance: sin acciones de crear, editar o eliminar
    expect(screen.queryByRole('button', { name: /Nueva categoría/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Editar/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Eliminar/i })).not.toBeInTheDocument();

    await user.click(incomeTab);
    expect(incomeTab).toHaveAttribute('aria-selected', 'true');
    expect(await within(panel).findByText('Salario')).toBeInTheDocument();
    expect(within(panel).getByText('Otros ingresos')).toBeInTheDocument();
    expect(within(panel).getByText('Protegida')).toBeInTheDocument();
    expect(within(panel).queryByText('Comida')).not.toBeInTheDocument();
  });
});
