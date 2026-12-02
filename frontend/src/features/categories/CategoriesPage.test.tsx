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
    transactionCount: 0,
    children: [],
  },
  {
    id: 2,
    name: 'Transporte',
    type: 'EXPENSE',
    color: '#3B82F6',
    icon: 'car',
    parentId: null,
    isDefault: false,
    transactionCount: 0,
    children: [],
  },
  {
    id: 3,
    name: 'Otros',
    type: 'EXPENSE',
    color: '#64748B',
    icon: 'ellipsis',
    parentId: null,
    isDefault: true,
    transactionCount: 0,
    children: [],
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
    transactionCount: 0,
    children: [],
  },
  {
    id: 8,
    name: 'Otros ingresos',
    type: 'INCOME',
    color: '#14B8A6',
    icon: 'wallet',
    parentId: null,
    isDefault: true,
    transactionCount: 0,
    children: [],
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

    // Protegida no muestra Eliminar; las demás exponen Editar y Eliminar en HU-4.4
    expect(screen.getByRole('button', { name: /Nueva categoría/i })).toBeInTheDocument();
    expect(within(panel).getByRole('button', { name: 'Editar Comida' })).toBeInTheDocument();
    expect(within(panel).getByRole('button', { name: 'Eliminar Comida' })).toBeInTheDocument();
    expect(within(panel).queryByRole('button', { name: 'Eliminar Otros' })).not.toBeInTheDocument();

    await user.click(incomeTab);
    expect(incomeTab).toHaveAttribute('aria-selected', 'true');
    expect(await within(panel).findByText('Salario')).toBeInTheDocument();
    expect(within(panel).getByText('Otros ingresos')).toBeInTheDocument();
    expect(within(panel).getByText('Protegida')).toBeInTheDocument();
    expect(
      within(panel).queryByRole('button', { name: 'Eliminar Otros ingresos' }),
    ).not.toBeInTheDocument();
    expect(within(panel).queryByText('Comida')).not.toBeInTheDocument();
  });
});

describe('Crear categoría personalizada (HU-4.2)', () => {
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

  it('crea una categoría personalizada eligiendo tipo, paleta de 12 colores e ícono y la muestra en la lista', async () => {
    const user = userEvent.setup();
    let incomeCategories = [...INCOME_FIXTURES];
    let createdPayload: unknown = null;

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_FIXTURES), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=INCOME') {
        return new Response(JSON.stringify(incomeCategories), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories' && init?.method === 'POST') {
        expect(new Headers(init.headers).get('Content-Type')).toBe('application/json');
        createdPayload = JSON.parse(String(init.body));
        const created: CategoryItem = {
          id: 99,
          name: 'Freelance',
          type: 'INCOME',
          color: '#16A34A',
          icon: 'briefcase',
          parentId: null,
          isDefault: false,
          transactionCount: 0,
          children: [],
        };
        incomeCategories = [...incomeCategories, created];
        return new Response(JSON.stringify(created), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
    });

    renderCategoriesPage();
    expect(await screen.findByText('Comida')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Nueva categoría/i }));

    const formSection = screen.getByRole('region', { name: 'Crear categoría' });
    const colorButtons = within(formSection).getAllByRole('button', { name: /^Color /i });
    const iconButtons = within(formSection).getAllByRole('button', { name: /^Ícono /i });
    expect(colorButtons).toHaveLength(12);
    expect(iconButtons).toHaveLength(16);

    await user.type(within(formSection).getByLabelText('Nombre de la categoría'), '  Freelance  ');
    await user.click(within(formSection).getByRole('button', { name: 'Ingreso' }));
    await user.click(within(formSection).getByRole('button', { name: 'Color Verde' }));
    await user.click(within(formSection).getByRole('button', { name: 'Ícono Trabajo' }));
    await user.click(within(formSection).getByRole('button', { name: 'Guardar categoría' }));

    await waitFor(() => {
      expect(createdPayload).toEqual({
        name: 'Freelance',
        type: 'INCOME',
        color: '#16A34A',
        icon: 'briefcase',
      });
    });

    expect(screen.queryByRole('region', { name: 'Crear categoría' })).not.toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Ingresos' })).toHaveAttribute('aria-selected', 'true');
    const panel = screen.getByRole('tabpanel');
    expect(await within(panel).findByText('Freelance')).toBeInTheDocument();
  });

  it('valida el nombre obligatorio en cliente y muestra error de conflicto 409 del servidor', async () => {
    const user = userEvent.setup();
    let postAttempts = 0;

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_FIXTURES), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories' && init?.method === 'POST') {
        postAttempts += 1;
        return new Response(
          JSON.stringify({
            code: 'CATEGORY_NAME_ALREADY_EXISTS',
            message: 'Ya tienes una categoría con ese nombre en este tipo. Elige otro nombre.',
            details: [],
          }),
          {
            status: 409,
            headers: { 'Content-Type': 'application/json' },
          },
        );
      }
      throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
    });

    renderCategoriesPage();
    expect(await screen.findByText('Comida')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /Nueva categoría/i }));
    const formSection = screen.getByRole('region', { name: 'Crear categoría' });

    await user.click(within(formSection).getByRole('button', { name: 'Guardar categoría' }));
    expect(
      await within(formSection).findByText('Escribe un nombre para la categoría.'),
    ).toBeInTheDocument();
    expect(postAttempts).toBe(0);

    await user.type(within(formSection).getByLabelText('Nombre de la categoría'), 'comida');
    await user.click(within(formSection).getByRole('button', { name: 'Guardar categoría' }));

    expect(
      await within(formSection).findByText(
        'Ya tienes una categoría con ese nombre en este tipo. Elige otro nombre.',
      ),
    ).toBeInTheDocument();
    expect(postAttempts).toBe(1);
    expect(screen.getByRole('region', { name: 'Crear categoría' })).toBeInTheDocument();
  });
});

describe('Subcategorías (HU-4.3)', () => {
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

  it('expande una categoría, crea una subcategoría heredando el tipo y la muestra anidada', async () => {
    const user = userEvent.setup();
    let expenseCategories: CategoryItem[] = [
      {
        ...EXPENSE_FIXTURES[0]!,
        children: [
          {
            id: 11,
            name: 'Restaurantes',
            type: 'EXPENSE',
            color: '#F97316',
            icon: 'utensils',
            parentId: 1,
            isDefault: false,
            transactionCount: 0,
            children: [],
          },
        ],
      },
      ...EXPENSE_FIXTURES.slice(1),
    ];
    let createdPayload: unknown = null;

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(expenseCategories), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories' && init?.method === 'POST') {
        expect(new Headers(init.headers).get('Content-Type')).toBe('application/json');
        createdPayload = JSON.parse(String(init.body));
        const created: CategoryItem = {
          id: 12,
          name: 'Mercado',
          type: 'EXPENSE',
          color: '#D97706',
          icon: 'shopping-bag',
          parentId: 1,
          isDefault: false,
          transactionCount: 0,
          children: [],
        };
        expenseCategories = expenseCategories.map((cat) =>
          cat.id === 1 ? { ...cat, children: [...cat.children, created] } : cat,
        );
        return new Response(JSON.stringify(created), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
    });

    renderCategoriesPage();
    const comidaToggle = await screen.findByRole('button', { name: /^Comida/i });
    expect(comidaToggle).toHaveAttribute('aria-expanded', 'false');

    await user.click(comidaToggle);
    expect(comidaToggle).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByText('Restaurantes')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /\+ Agregar subcategoría/i }));

    const formSection = screen.getByRole('region', { name: 'Crear subcategoría' });
    expect(within(formSection).queryByRole('button', { name: 'Gasto' })).not.toBeInTheDocument();
    expect(within(formSection).queryByRole('button', { name: 'Ingreso' })).not.toBeInTheDocument();

    await user.type(within(formSection).getByLabelText('Nombre de la subcategoría'), 'Mercado');
    await user.click(within(formSection).getByRole('button', { name: 'Color Ámbar' }));
    await user.click(within(formSection).getByRole('button', { name: 'Ícono Compras' }));
    await user.click(within(formSection).getByRole('button', { name: 'Guardar subcategoría' }));

    await waitFor(() => {
      expect(createdPayload).toEqual({
        name: 'Mercado',
        color: '#D97706',
        icon: 'shopping-bag',
        parentId: 1,
      });
    });

    expect(screen.queryByRole('region', { name: 'Crear subcategoría' })).not.toBeInTheDocument();
    expect(await screen.findByText('Mercado')).toBeInTheDocument();
  });

  it('muestra error 409 al repetir nombre de subcategoría en el mismo padre', async () => {
    const user = userEvent.setup();

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(EXPENSE_FIXTURES), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories' && init?.method === 'POST') {
        return new Response(
          JSON.stringify({
            code: 'CATEGORY_NAME_ALREADY_EXISTS',
            message: 'Ya tienes una subcategoría con ese nombre en esta categoría. Elige otro nombre.',
            details: [],
          }),
          {
            status: 409,
            headers: { 'Content-Type': 'application/json' },
          },
        );
      }
      throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
    });

    renderCategoriesPage();
    await user.click(await screen.findByRole('button', { name: /^Comida/i }));
    expect(screen.getByText('Aún no tiene subcategorías.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /\+ Agregar subcategoría/i }));
    const formSection = screen.getByRole('region', { name: 'Crear subcategoría' });
    await user.type(within(formSection).getByLabelText('Nombre de la subcategoría'), 'Mercado');
    await user.click(within(formSection).getByRole('button', { name: 'Guardar subcategoría' }));

    expect(
      await within(formSection).findByText(
        'Ya tienes una subcategoría con ese nombre en esta categoría. Elige otro nombre.',
      ),
    ).toBeInTheDocument();
  });
});

describe('Editar y eliminar categorías (HU-4.4)', () => {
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

  it('edita una categoría enviando PATCH sin selector de tipo y actualiza la lista', async () => {
    const user = userEvent.setup();
    let expenseCategories = [...EXPENSE_FIXTURES];
    let patchedPayload: unknown = null;

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(expenseCategories), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories/1' && init?.method === 'PATCH') {
        expect(new Headers(init.headers).get('Content-Type')).toBe('application/json');
        patchedPayload = JSON.parse(String(init.body));
        const updated: CategoryItem = {
          ...EXPENSE_FIXTURES[0]!,
          name: 'Alimentación',
          color: '#D97706',
          icon: 'coffee',
        };
        expenseCategories = expenseCategories.map((c) => (c.id === 1 ? updated : c));
        return new Response(JSON.stringify(updated), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
    });

    renderCategoriesPage();
    expect(await screen.findByText('Comida')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Editar Comida' }));

    const formSection = screen.getByRole('region', { name: 'Editar categoría' });
    expect(within(formSection).queryByRole('button', { name: 'Gasto' })).not.toBeInTheDocument();
    const nameInput = within(formSection).getByLabelText('Nombre de la categoría');
    expect(nameInput).toHaveValue('Comida');

    await user.clear(nameInput);
    await user.type(nameInput, 'Alimentación');
    await user.click(within(formSection).getByRole('button', { name: 'Color Ámbar' }));
    await user.click(within(formSection).getByRole('button', { name: 'Ícono Café' }));
    await user.click(within(formSection).getByRole('button', { name: 'Guardar cambios' }));

    await waitFor(() => {
      expect(patchedPayload).toEqual({
        name: 'Alimentación',
        color: '#D97706',
        icon: 'coffee',
      });
    });

    expect(await screen.findByText('Alimentación')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Editar categoría' })).not.toBeInTheDocument();
  });

  it('elimina una categoría sin movimientos directamente y exige reasignación cuando tiene movimientos', async () => {
    const user = userEvent.setup();
    let expenseCategories: CategoryItem[] = [
      {
        ...EXPENSE_FIXTURES[0]!,
        transactionCount: 3,
        children: [
          {
            id: 11,
            name: 'Mercado',
            type: 'EXPENSE',
            color: '#F97316',
            icon: 'shopping-bag',
            parentId: 1,
            isDefault: false,
            transactionCount: 1,
            children: [],
          },
        ],
      },
      ...EXPENSE_FIXTURES.slice(1),
    ];
    const deleteUrls: string[] = [];

    mockAuthenticatedUserFetch(async (url, init) => {
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(expenseCategories), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url.startsWith('/api/v1/categories/') && init?.method === 'DELETE') {
        deleteUrls.push(url);
        if (url === '/api/v1/categories/2') {
          expenseCategories = expenseCategories.filter((c) => c.id !== 2);
        } else if (url === '/api/v1/categories/1?reassignTo=3') {
          expenseCategories = expenseCategories.filter((c) => c.id !== 1);
        }
        return new Response(null, { status: 204 });
      }
      throw new Error(`Unexpected fetch: ${init?.method ?? 'GET'} ${url}`);
    });

    renderCategoriesPage();
    expect(await screen.findByText('Transporte')).toBeInTheDocument();

    // Sin movimientos: elimina directamente sin selector
    await user.click(screen.getByRole('button', { name: 'Eliminar Transporte' }));
    const simpleDialog = screen.getByRole('dialog');
    expect(within(simpleDialog).queryByLabelText('Categoría destino')).not.toBeInTheDocument();
    await user.click(within(simpleDialog).getByRole('button', { name: 'Eliminar categoría' }));

    await waitFor(() => {
      expect(deleteUrls).toContain('/api/v1/categories/2');
    });
    expect(screen.queryByText('Transporte')).not.toBeInTheDocument();

    // Con movimientos: muestra conteo afectado y selector excluyendo la propia categoría e hijas
    await user.click(screen.getByRole('button', { name: 'Eliminar Comida' }));
    const reassignDialog = screen.getByRole('dialog');
    expect(within(reassignDialog).getByText(/3 movimientos asociados/i)).toBeInTheDocument();

    const targetSelect = within(reassignDialog).getByLabelText('Categoría destino');
    expect(within(targetSelect).getByRole('option', { name: 'Otros' })).toBeInTheDocument();
    expect(within(targetSelect).queryByRole('option', { name: 'Comida' })).not.toBeInTheDocument();
    expect(
      within(targetSelect).queryByRole('option', { name: /Mercado/i }),
    ).not.toBeInTheDocument();

    await user.selectOptions(targetSelect, '3');
    await user.click(
      within(reassignDialog).getByRole('button', { name: 'Reasignar y eliminar' }),
    );

    await waitFor(() => {
      expect(deleteUrls).toContain('/api/v1/categories/1?reassignTo=3');
    });
    expect(screen.queryByText('Comida')).not.toBeInTheDocument();
  });
});
