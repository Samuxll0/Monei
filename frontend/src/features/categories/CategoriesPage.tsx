import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ProfileMenu } from '../auth/ProfileMenu';
import { CategoryIcon } from './CategoryIcon';
import {
  CATEGORIES_QUERY_KEY,
  listCategories,
  type CategoryType,
} from './categoriesApi';

const CATEGORY_TABS: ReadonlyArray<{ type: CategoryType; label: string }> = [
  { type: 'EXPENSE', label: 'Gastos' },
  { type: 'INCOME', label: 'Ingresos' },
];

export function CategoriesPage() {
  const [activeType, setActiveType] = useState<CategoryType>('EXPENSE');

  const categoriesQuery = useQuery({
    queryKey: [...CATEGORIES_QUERY_KEY, activeType],
    queryFn: () => listCategories(activeType),
  });

  const categories = categoriesQuery.data ?? [];

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-sm font-semibold text-teal-700 hover:underline"
            >
              ← Volver al inicio
            </Link>
            <h1 className="text-2xl font-bold text-slate-900">Categorías</h1>
            <p className="text-sm text-slate-600">
              Tus categorías iniciales listas para organizar gastos e ingresos.
            </p>
          </div>
          <ProfileMenu />
        </header>

        <div
          role="tablist"
          aria-label="Tipo de categoría"
          className="mb-5 grid grid-cols-2 gap-2 rounded-2xl border border-slate-200 bg-white p-1.5 shadow-xs"
        >
          {CATEGORY_TABS.map((tab) => {
            const isSelected = activeType === tab.type;
            return (
              <button
                key={tab.type}
                type="button"
                role="tab"
                id={`tab-${tab.type}`}
                aria-selected={isSelected}
                aria-controls="categories-tabpanel"
                onClick={() => setActiveType(tab.type)}
                className={`min-h-11 rounded-xl px-4 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 ${
                  isSelected
                    ? 'bg-teal-700 text-white shadow-xs'
                    : 'text-slate-700 hover:bg-slate-100'
                }`}
              >
                {tab.label}
              </button>
            );
          })}
        </div>

        <section
          id="categories-tabpanel"
          role="tabpanel"
          aria-labelledby={`tab-${activeType}`}
        >
          {categoriesQuery.isLoading ? (
            <div
              role="status"
              aria-live="polite"
              className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
            >
              <p className="text-base font-medium text-slate-800">
                Cargando tus categorías…
              </p>
              <p className="mt-1 text-sm text-slate-500">
                Consultando tus categorías disponibles.
              </p>
            </div>
          ) : categoriesQuery.isError ? (
            <div
              role="alert"
              className="space-y-4 rounded-2xl border border-red-200 bg-white p-5 shadow-sm"
            >
              <div className="space-y-1">
                <p className="text-base font-semibold text-slate-900">
                  No pudimos cargar tus categorías
                </p>
                <p className="text-sm text-slate-600">
                  Revisa tu conexión e intenta de nuevo.
                </p>
              </div>
              <button
                type="button"
                onClick={() => void categoriesQuery.refetch()}
                disabled={categoriesQuery.isFetching}
                className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
              >
                {categoriesQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
              </button>
            </div>
          ) : categories.length === 0 ? (
            <div className="rounded-2xl border border-dashed border-slate-300 bg-white p-6 text-center shadow-xs">
              <p className="text-base font-semibold text-slate-900">
                No tienes categorías en esta pestaña
              </p>
              <p className="mt-1 text-sm text-slate-600">
                Tus categorías predeterminadas aparecerán aquí cuando estén disponibles.
              </p>
            </div>
          ) : (
            <ul className="space-y-3">
              {categories.map((category) => (
                <li
                  key={category.id}
                  className="flex items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs"
                >
                  <div className="flex min-w-0 items-center gap-3">
                    <span
                      data-testid={`category-color-${category.id}`}
                      style={{ backgroundColor: category.color }}
                      className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl text-white shadow-xs"
                    >
                      <CategoryIcon icon={category.icon} className="h-5 w-5" />
                    </span>
                    <div className="min-w-0">
                      <p className="truncate text-base font-semibold text-slate-900">
                        {category.name}
                      </p>
                      <p className="text-xs text-slate-500">
                        {category.type === 'EXPENSE' ? 'Gasto' : 'Ingreso'}
                      </p>
                    </div>
                  </div>
                  {category.isDefault ? (
                    <span className="inline-flex shrink-0 items-center rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
                      Protegida
                    </span>
                  ) : null}
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </main>
  );
}
