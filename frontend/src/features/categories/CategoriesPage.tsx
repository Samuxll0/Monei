import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { ProfileMenu } from '../auth/ProfileMenu';
import { CategoryForm } from './CategoryForm';
import { CategoryIcon } from './CategoryIcon';
import {
  DeleteCategoryDialog,
  type ReplacementCategoryOption,
} from './DeleteCategoryDialog';
import {
  CATEGORIES_QUERY_KEY,
  createCategory,
  deleteCategory,
  listCategories,
  updateCategory,
  type CategoryItem,
  type CategoryType,
  type CreateCategoryPayload,
  type UpdateCategoryPayload,
} from './categoriesApi';

const CATEGORY_TABS: ReadonlyArray<{ type: CategoryType; label: string }> = [
  { type: 'EXPENSE', label: 'Gastos' },
  { type: 'INCOME', label: 'Ingresos' },
];

function buildReplacementOptions(
  categories: readonly CategoryItem[],
  target: CategoryItem | null,
): ReplacementCategoryOption[] {
  if (!target) {
    return [];
  }

  const excludedIds = new Set<number>([
    target.id,
    ...target.children.map((child) => child.id),
  ]);

  const options: ReplacementCategoryOption[] = [];
  for (const root of categories) {
    if (root.type !== target.type) {
      continue;
    }
    if (!excludedIds.has(root.id)) {
      options.push({ id: root.id, label: root.name });
    }
    for (const child of root.children) {
      if (!excludedIds.has(child.id)) {
        options.push({ id: child.id, label: `${root.name} › ${child.name}` });
      }
    }
  }

  return options.sort((a, b) => {
    const aIsDefault = categories.some((c) => c.id === a.id && c.isDefault);
    const bIsDefault = categories.some((c) => c.id === b.id && c.isDefault);
    if (aIsDefault && !bIsDefault) {
      return -1;
    }
    if (!aIsDefault && bIsDefault) {
      return 1;
    }
    return 0;
  });
}

export function CategoriesPage() {
  const queryClient = useQueryClient();
  const [activeType, setActiveType] = useState<CategoryType>('EXPENSE');
  const [showCreateForm, setShowCreateForm] = useState(false);
  const [subcategoryParent, setSubcategoryParent] = useState<CategoryItem | null>(null);
  const [editingCategory, setEditingCategory] = useState<CategoryItem | null>(null);
  const [deletingCategory, setDeletingCategory] = useState<CategoryItem | null>(null);
  const [forcedAffectedCount, setForcedAffectedCount] = useState<number | null>(null);
  const [expandedIds, setExpandedIds] = useState<number[]>([]);
  const [formError, setFormError] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [feedbackBanner, setFeedbackBanner] = useState<string | null>(null);

  const categoriesQuery = useQuery({
    queryKey: [...CATEGORIES_QUERY_KEY, activeType],
    queryFn: () => listCategories(activeType),
  });

  const createMutation = useMutation({
    mutationFn: (payload: CreateCategoryPayload) => createCategory(payload),
    onSuccess: async (created) => {
      setFormError(null);
      if (created.parentId !== null) {
        const parentId = created.parentId;
        setSubcategoryParent(null);
        setExpandedIds((current) =>
          current.includes(parentId) ? current : [...current, parentId],
        );
        setFeedbackBanner(`Subcategoría «${created.name}» creada correctamente.`);
      } else {
        setShowCreateForm(false);
        setActiveType(created.type);
        setFeedbackBanner(`Categoría «${created.name}» creada correctamente.`);
      }
      await queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY });
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setFormError(error.message);
      } else {
        setFormError('No pudimos guardar la categoría. Revisa tu conexión e intenta de nuevo.');
      }
    },
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: UpdateCategoryPayload }) =>
      updateCategory(id, payload),
    onSuccess: async (updated) => {
      setFormError(null);
      setEditingCategory(null);
      setFeedbackBanner(`«${updated.name}» actualizada correctamente.`);
      await queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY });
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setFormError(error.message);
      } else {
        setFormError(
          'No pudimos actualizar la categoría. Revisa tu conexión e intenta de nuevo.',
        );
      }
    },
  });

  const deleteMutation = useMutation({
    mutationFn: ({ id, reassignTo }: { id: number; reassignTo?: number | null }) =>
      deleteCategory(id, reassignTo),
    onSuccess: async () => {
      const targetName = deletingCategory?.name ?? 'la categoría';
      setDeleteError(null);
      setForcedAffectedCount(null);
      setDeletingCategory(null);
      setFeedbackBanner(`«${targetName}» eliminada correctamente.`);
      await queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY });
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        if (error.apiError?.code === 'CATEGORY_HAS_TRANSACTIONS') {
          const detail = error.apiError.details.find((item) =>
            item.startsWith('transactionCount:'),
          );
          const parsedCount = detail ? Number(detail.split(':')[1]?.trim()) : NaN;
          if (Number.isFinite(parsedCount) && parsedCount > 0) {
            setForcedAffectedCount(parsedCount);
          }
        }
        setDeleteError(error.message);
      } else {
        setDeleteError(
          'No pudimos eliminar la categoría. Revisa tu conexión e intenta de nuevo.',
        );
      }
    },
  });

  const categories = useMemo(() => categoriesQuery.data ?? [], [categoriesQuery.data]);

  const replacementOptions = useMemo(
    () => buildReplacementOptions(categories, deletingCategory),
    [categories, deletingCategory],
  );

  const toggleExpanded = (categoryId: number) => {
    setExpandedIds((current) =>
      current.includes(categoryId)
        ? current.filter((id) => id !== categoryId)
        : [...current, categoryId],
    );
  };

  const openCreateRoot = () => {
    setFormError(null);
    setFeedbackBanner(null);
    setSubcategoryParent(null);
    setEditingCategory(null);
    setShowCreateForm((current) => !current);
  };

  const openEditForm = (category: CategoryItem) => {
    setFormError(null);
    setFeedbackBanner(null);
    setShowCreateForm(false);
    setSubcategoryParent(null);
    setEditingCategory(category);
  };

  const openDeleteDialog = (category: CategoryItem) => {
    setDeleteError(null);
    setForcedAffectedCount(null);
    setFeedbackBanner(null);
    setDeletingCategory(category);
  };

  const isFormOpen = showCreateForm || subcategoryParent !== null || editingCategory !== null;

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
              Organiza, edita y administra tus categorías y subcategorías de gastos e ingresos.
            </p>
          </div>
          <ProfileMenu />
        </header>

        <div className="mb-4 flex items-center justify-end">
          <button
            type="button"
            onClick={openCreateRoot}
            className="inline-flex min-h-11 items-center justify-center rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
          >
            {showCreateForm ? 'Cerrar formulario' : '+ Nueva categoría'}
          </button>
        </div>

        {feedbackBanner ? (
          <div
            role="status"
            aria-live="polite"
            className="mb-4 rounded-xl border border-teal-200 bg-teal-50 px-4 py-3 text-sm font-medium text-teal-900"
          >
            {feedbackBanner}
          </div>
        ) : null}

        {isFormOpen ? (
          <CategoryForm
            defaultType={activeType}
            parentCategory={subcategoryParent}
            editingCategory={editingCategory}
            onSubmitCategory={async (payload) => {
              if (editingCategory) {
                await updateMutation.mutateAsync({
                  id: editingCategory.id,
                  payload: {
                    name: payload.name,
                    color: payload.color,
                    icon: payload.icon,
                  },
                });
              } else {
                await createMutation.mutateAsync(payload);
              }
            }}
            onCancel={() => {
              setFormError(null);
              setShowCreateForm(false);
              setSubcategoryParent(null);
              setEditingCategory(null);
            }}
            serverError={formError}
            isSubmitting={createMutation.isPending || updateMutation.isPending}
          />
        ) : null}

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
              {categories.map((category) => {
                const isExpanded = expandedIds.includes(category.id);
                const subCount = category.children.length;

                return (
                  <li
                    key={category.id}
                    className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs"
                  >
                    <button
                      type="button"
                      aria-expanded={isExpanded}
                      aria-controls={`subcategories-${category.id}`}
                      onClick={() => toggleExpanded(category.id)}
                      className="flex min-h-16 w-full items-center justify-between gap-3 p-4 text-left transition hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-teal-700"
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
                            {subCount > 0
                              ? ` · ${subCount} ${subCount === 1 ? 'subcategoría' : 'subcategorías'}`
                              : ''}
                          </p>
                        </div>
                      </div>
                      <div className="flex shrink-0 items-center gap-2">
                        {category.isDefault ? (
                          <span className="inline-flex items-center rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
                            Protegida
                          </span>
                        ) : null}
                        <svg
                          aria-hidden="true"
                          viewBox="0 0 24 24"
                          fill="none"
                          stroke="currentColor"
                          strokeWidth={2}
                          strokeLinecap="round"
                          strokeLinejoin="round"
                          className={`h-5 w-5 text-slate-500 transition-transform ${
                            isExpanded ? 'rotate-180' : ''
                          }`}
                        >
                          <path d="m6 9 6 6 6-6" />
                        </svg>
                      </div>
                    </button>

                    <div className="flex flex-wrap items-center justify-end gap-2 border-t border-slate-100 px-4 py-2">
                      <button
                        type="button"
                        aria-label={`Editar ${category.name}`}
                        onClick={() => openEditForm(category)}
                        className="inline-flex min-h-11 items-center justify-center rounded-xl px-3 text-sm font-semibold text-teal-800 transition hover:bg-teal-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                      >
                        Editar
                      </button>
                      {!category.isDefault ? (
                        <button
                          type="button"
                          aria-label={`Eliminar ${category.name}`}
                          onClick={() => openDeleteDialog(category)}
                          className="inline-flex min-h-11 items-center justify-center rounded-xl px-3 text-sm font-semibold text-red-700 transition hover:bg-red-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                        >
                          Eliminar
                        </button>
                      ) : null}
                    </div>

                    {isExpanded ? (
                      <div
                        id={`subcategories-${category.id}`}
                        className="border-t border-slate-100 bg-slate-50/70 px-4 py-3"
                      >
                        {subCount === 0 ? (
                          <p className="mb-3 text-sm text-slate-600">
                            Aún no tiene subcategorías.
                          </p>
                        ) : (
                          <ul className="mb-3 space-y-2">
                            {category.children.map((child) => (
                              <li
                                key={child.id}
                                className="flex items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-3 py-2"
                              >
                                <div className="flex min-w-0 items-center gap-3">
                                  <span
                                    data-testid={`category-color-${child.id}`}
                                    style={{ backgroundColor: child.color }}
                                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-white"
                                  >
                                    <CategoryIcon icon={child.icon} className="h-4 w-4" />
                                  </span>
                                  <span className="truncate text-sm font-medium text-slate-900">
                                    {child.name}
                                  </span>
                                </div>
                                <div className="flex shrink-0 items-center gap-1">
                                  <button
                                    type="button"
                                    aria-label={`Editar ${child.name}`}
                                    onClick={() => openEditForm(child)}
                                    className="inline-flex min-h-11 items-center justify-center rounded-xl px-2.5 text-xs font-semibold text-teal-800 transition hover:bg-teal-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                                  >
                                    Editar
                                  </button>
                                  <button
                                    type="button"
                                    aria-label={`Eliminar ${child.name}`}
                                    onClick={() => openDeleteDialog(child)}
                                    className="inline-flex min-h-11 items-center justify-center rounded-xl px-2.5 text-xs font-semibold text-red-700 transition hover:bg-red-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                                  >
                                    Eliminar
                                  </button>
                                </div>
                              </li>
                            ))}
                          </ul>
                        )}
                        <button
                          type="button"
                          onClick={() => {
                            setFormError(null);
                            setFeedbackBanner(null);
                            setShowCreateForm(false);
                            setEditingCategory(null);
                            setSubcategoryParent(category);
                          }}
                          className="inline-flex min-h-11 w-full items-center justify-center rounded-xl border border-teal-700 bg-white px-4 py-2 text-sm font-semibold text-teal-800 transition hover:bg-teal-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                        >
                          + Agregar subcategoría
                        </button>
                      </div>
                    ) : null}
                  </li>
                );
              })}
            </ul>
          )}
        </section>

        {deletingCategory ? (
          <DeleteCategoryDialog
            category={deletingCategory}
            replacementOptions={replacementOptions}
            affectedTransactions={
              forcedAffectedCount ?? deletingCategory.transactionCount
            }
            isSubmitting={deleteMutation.isPending}
            error={deleteError}
            onCancel={() => {
              setDeleteError(null);
              setForcedAffectedCount(null);
              setDeletingCategory(null);
            }}
            onConfirm={(reassignTo) => {
              deleteMutation.mutate({
                id: deletingCategory.id,
                reassignTo,
              });
            }}
          />
        ) : null}
      </div>
    </main>
  );
}
