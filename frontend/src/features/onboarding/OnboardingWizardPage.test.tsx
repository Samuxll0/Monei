import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import type { AccountWithBalance } from '../accounts/accountsApi';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import type { CategoryItem } from '../categories/categoriesApi';
import { SettingsProvider } from '../settings/SettingsContext';
import { OnboardingWizardPage } from './OnboardingWizardPage';
import { TutorialPage } from './TutorialPage';

function renderWizardApp(initialEntry = '/') {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <SettingsProvider>
          <MemoryRouter initialEntries={[initialEntry]}>
            <Routes>
              <Route element={<RutaProtegida />}>
                <Route path="/" element={<h1>Inicio Monei</h1>} />
                <Route path="/tutorial" element={<TutorialPage />} />
                <Route path="/onboarding" element={<OnboardingWizardPage />} />
                <Route path="/movimientos/nuevo" element={<h1>Nuevo movimiento</h1>} />
              </Route>
              <Route path="/login" element={<h1>Inicia sesión</h1>} />
            </Routes>
          </MemoryRouter>
        </SettingsProvider>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

function createExpenseCategoriesFixture(): CategoryItem[] {
  return [
    {
      id: 1,
      name: 'Alimentación',
      type: 'EXPENSE',
      color: '#F97316',
      icon: 'utensils',
      parentId: null,
      isDefault: true,
      transactionCount: 0,
      children: [],
    },
    {
      id: 2,
      name: 'Antojos',
      type: 'EXPENSE',
      color: '#EC4899',
      icon: 'coffee',
      parentId: null,
      isDefault: false,
      transactionCount: 0,
      children: [],
    },
  ];
}

function buildAccountFixture(
  id: number,
  name: string,
  balance = 50000,
  currency: 'COP' | 'USD' | 'EUR' = 'COP',
): AccountWithBalance {
  return {
    id,
    name,
    type: 'CASH',
    currency,
    initialBalance: balance,
    balance,
    archived: false,
    isDefault: id === 1,
    hasTransactions: false,
    createdAt: '2026-12-07T10:00:00Z',
    updatedAt: '2026-12-07T10:00:00Z',
  };
}

describe('Configuración guiada (HU-9.2)', () => {
  beforeEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    localStorage.clear();
    sessionStorage.clear();
  });

  afterEach(() => {
    cleanup();
    clearAuthSessionState();
    clearAuthApiCache();
    document.documentElement.classList.remove('dark');
    vi.restoreAllMocks();
  });

  it('sigue el orden tutorial -> configuración guiada -> inicio y guía los 4 pasos reutilizando formularios', async () => {
    const user = userEvent.setup();
    let tutorialCompleted = false;
    let onboardingCompleted = false;
    let mainCurrency: 'COP' | 'USD' | 'EUR' = 'COP';
    const accounts: AccountWithBalance[] = [];
    let expenseCategories = createExpenseCategoriesFixture();
    const incomeCategories: CategoryItem[] = [
      {
        id: 10,
        name: 'Salario',
        type: 'INCOME',
        color: '#10B981',
        icon: 'briefcase',
        parentId: null,
        isDefault: true,
        transactionCount: 0,
        children: [],
      },
    ];
    const patchHistory: Array<Record<string, unknown>> = [];

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency,
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted,
            tutorialCompleted,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as {
          mainCurrency?: 'COP' | 'USD' | 'EUR';
          tutorialCompleted?: boolean;
          onboardingCompleted?: boolean;
        };
        patchHistory.push(body);
        if (body.mainCurrency) {
          mainCurrency = body.mainCurrency;
        }
        if (typeof body.tutorialCompleted === 'boolean') {
          tutorialCompleted = body.tutorialCompleted;
        }
        if (typeof body.onboardingCompleted === 'boolean') {
          onboardingCompleted = body.onboardingCompleted;
        }
        return new Response(
          JSON.stringify({
            mainCurrency,
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted,
            tutorialCompleted,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts,
            summary: {
              totalBalance: accounts.reduce((sum, item) => sum + item.balance, 0),
              currency: mainCurrency,
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts' && method === 'POST') {
        const body = JSON.parse(String(init?.body)) as {
          name: string;
          type: 'CASH' | 'BANK' | 'DIGITAL_WALLET' | 'CARD';
          initialBalance: number;
        };
        const created: AccountWithBalance = {
          id: accounts.length + 1,
          name: body.name,
          type: body.type,
          currency: mainCurrency,
          initialBalance: Number(body.initialBalance),
          balance: Number(body.initialBalance),
          archived: false,
          isDefault: accounts.length === 0,
          hasTransactions: false,
          createdAt: '2026-12-07T10:00:00Z',
          updatedAt: '2026-12-07T10:00:00Z',
        };
        accounts.push(created);
        return new Response(JSON.stringify(created), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=EXPENSE' && method === 'GET') {
        return new Response(JSON.stringify(expenseCategories), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories?type=INCOME' && method === 'GET') {
        return new Response(JSON.stringify(incomeCategories), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories' && method === 'POST') {
        const body = JSON.parse(String(init?.body)) as {
          name: string;
          type: 'EXPENSE' | 'INCOME';
          color: string;
          icon: string;
        };
        const created: CategoryItem = {
          id: 99,
          name: body.name,
          type: body.type,
          color: body.color,
          icon: body.icon,
          parentId: null,
          isDefault: false,
          transactionCount: 0,
          children: [],
        };
        expenseCategories = [...expenseCategories, created];
        return new Response(JSON.stringify(created), {
          status: 201,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories/2' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as {
          name: string;
          color: string;
          icon: string;
        };
        expenseCategories = expenseCategories.map((cat) =>
          cat.id === 2 ? { ...cat, ...body } : cat,
        );
        const updated = expenseCategories.find((cat) => cat.id === 2)!;
        return new Response(JSON.stringify(updated), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      if (url === '/api/v1/categories/2' && method === 'DELETE') {
        expenseCategories = expenseCategories.filter((cat) => cat.id !== 2);
        return new Response(null, { status: 204 });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    const firstMount = renderWizardApp('/');

    // 1. Primero abre /tutorial y al saltarlo pasa a /onboarding
    expect(await screen.findByText('Paso 1 de 3')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Saltar' }));

    expect(await screen.findByText('Paso 1 de 4')).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: 'Elige tu moneda principal' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('navigation', { name: 'Navegación principal' })).not.toBeInTheDocument();

    // Paso 1: elegir USD y persistir al continuar
    await user.click(screen.getByRole('radio', { name: /Dólar estadounidense \(USD\)/i }));
    await user.click(screen.getByRole('button', { name: 'Continuar' }));

    expect(await screen.findByText('Paso 2 de 4')).toBeInTheDocument();
    expect(patchHistory).toContainEqual({ mainCurrency: 'USD' });

    // Paso 2: sin cuenta no deja continuar; reutiliza AccountForm para crearla
    const continueAccountBtn = screen.getByRole('button', { name: 'Continuar' });
    expect(continueAccountBtn).toBeDisabled();
    expect(screen.getByText(/Crea al menos una cuenta para continuar/i)).toBeInTheDocument();

    await user.type(screen.getByLabelText('Nombre de la cuenta'), 'Billetera USD');
    await user.type(screen.getByLabelText(/Saldo inicial/i), '250');
    await user.click(screen.getByRole('button', { name: 'Guardar cuenta' }));

    expect(await screen.findByText(/Cuenta «Billetera USD» creada con éxito\./i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Continuar' })).toBeEnabled();
    await user.click(screen.getByRole('button', { name: 'Continuar' }));

    // Paso 3: revisa categorías (crear, editar, eliminar) usando CategoryForm y DeleteCategoryDialog
    expect(await screen.findByText('Paso 3 de 4')).toBeInTheDocument();
    expect(await screen.findByText('Alimentación')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: '+ Nueva categoría' }));
    await user.type(screen.getByLabelText('Nombre de la categoría'), 'Mascotas');
    await user.click(screen.getByRole('button', { name: 'Guardar categoría' }));
    expect(await screen.findByText('Mascotas')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Editar Antojos' }));
    const nameInput = screen.getByLabelText('Nombre de la categoría');
    await user.clear(nameInput);
    await user.type(nameInput, 'Cafés');
    await user.click(screen.getByRole('button', { name: 'Guardar cambios' }));
    expect(await screen.findByText('Cafés')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Eliminar Cafés' }));
    await user.click(screen.getByRole('button', { name: 'Eliminar categoría' }));
    await waitFor(() => {
      expect(screen.queryByText('Cafés')).not.toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: 'Finalizar' }));

    // Paso 4: pantalla final con botón «Registrar mi primer gasto» y persistencia
    expect(await screen.findByText('Paso 4 de 4')).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { name: '¡Todo listo para empezar!' }),
    ).toBeInTheDocument();
    expect(patchHistory).toContainEqual({ onboardingCompleted: true });

    const firstExpenseLink = screen.getByRole('link', { name: 'Registrar mi primer gasto' });
    expect(firstExpenseLink).toHaveAttribute('href', '/movimientos/nuevo');

    // Al reingresar no vuelve a mostrar /onboarding
    firstMount.unmount();
    clearAuthSessionState();
    clearAuthApiCache();

    renderWizardApp('/');
    expect(await screen.findByRole('heading', { name: 'Inicio Monei' })).toBeInTheDocument();
    expect(screen.getByRole('navigation', { name: 'Navegación principal' })).toBeInTheDocument();
  });

  it('usuario que ya tiene cuentas puede continuar y finalizar sin crear otra, y reanuda donde quedó', async () => {
    const user = userEvent.setup();
    let mainCurrency: 'COP' | 'USD' | 'EUR' = 'USD';
    let onboardingCompleted = false;
    const existingAccounts = [buildAccountFixture(1, 'Efectivo previo', 120000, 'USD')];

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency,
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        const body = JSON.parse(String(init?.body)) as {
          mainCurrency?: 'COP' | 'USD' | 'EUR';
          onboardingCompleted?: boolean;
        };
        if (body.mainCurrency) {
          mainCurrency = body.mainCurrency;
        }
        if (typeof body.onboardingCompleted === 'boolean') {
          onboardingCompleted = body.onboardingCompleted;
        }
        return new Response(
          JSON.stringify({
            mainCurrency,
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts' && method === 'GET') {
        return new Response(
          JSON.stringify({
            accounts: existingAccounts,
            summary: {
              totalBalance: 120000,
              currency: 'USD',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/categories?type=EXPENSE' && method === 'GET') {
        return new Response(JSON.stringify(createExpenseCategoriesFixture()), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    // Como ya tiene cuenta activa, reanuda directamente en el paso 3 (Categorías)
    renderWizardApp('/');

    expect(await screen.findByText('Paso 3 de 4')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Revisa tus categorías' })).toBeInTheDocument();

    // Si vuelve atrás al paso 2, ve su cuenta previa y puede continuar sin crear otra
    await user.click(screen.getByRole('button', { name: 'Atrás' }));
    expect(await screen.findByText('Efectivo previo')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Continuar' }));

    await user.click(await screen.findByRole('button', { name: 'Finalizar' }));
    expect(await screen.findByText('Paso 4 de 4')).toBeInTheDocument();
    expect(onboardingCompleted).toBe(true);
  });

  it('si el usuario guardó moneda distinta de COP sin cuenta y se interrumpió, reanuda en el paso 2', async () => {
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
      if (url === '/api/v1/settings') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'EUR',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts') {
        return new Response(
          JSON.stringify({
            accounts: [],
            summary: {
              totalBalance: 0,
              currency: 'EUR',
              hasMultipleCurrencies: false,
              warning: null,
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderWizardApp('/');

    expect(await screen.findByText('Paso 2 de 4')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Crea tu primera cuenta' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Continuar' })).toBeDisabled();
  });

  it('muestra error del backend si intenta finalizar sin cuentas y redirige si onboarding ya terminó', async () => {
    const user = userEvent.setup();

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = init?.method ?? 'GET';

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
      if (url === '/api/v1/settings' && method === 'GET') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: false,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/settings' && method === 'PATCH') {
        return new Response(
          JSON.stringify({
            code: 'ONBOARDING_REQUIRES_ACCOUNT',
            message: 'Debes crear al menos una cuenta activa antes de finalizar la configuración inicial.',
            details: [],
          }),
          { status: 409, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts') {
        return new Response(
          JSON.stringify({
            accounts: [buildAccountFixture(1, 'Efectivo', 0, 'COP')],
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
      if (url === '/api/v1/categories?type=EXPENSE') {
        return new Response(JSON.stringify(createExpenseCategoriesFixture()), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${method} ${url}`);
    });

    const wizardMount = renderWizardApp('/onboarding');
    expect(await screen.findByText('Paso 3 de 4')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Finalizar' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(
      /Debes crear al menos una cuenta activa antes de finalizar la configuración inicial\./i,
    );
    expect(screen.getByText('Paso 3 de 4')).toBeInTheDocument();

    wizardMount.unmount();
    clearAuthSessionState();
    clearAuthApiCache();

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
      if (url === '/api/v1/settings') {
        return new Response(
          JSON.stringify({
            mainCurrency: 'COP',
            dateFormat: 'DD/MM/YYYY',
            monthStartDay: 1,
            theme: 'SYSTEM',
            onboardingCompleted: true,
            tutorialCompleted: true,
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/accounts') {
        return new Response(
          JSON.stringify({
            accounts: [buildAccountFixture(1, 'Efectivo', 0, 'COP')],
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
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderWizardApp('/onboarding');
    expect(await screen.findByRole('heading', { name: 'Inicio Monei' })).toBeInTheDocument();
  });
});
