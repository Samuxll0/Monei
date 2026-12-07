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
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pt-6 pb-28 sm:max-w-lg sm:pt-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ← Volver al inicio
            </Link>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">Categorías</h1>
            <p className="text-sm text-monei-muted">
              Organiza, edita y administra tus categorías y subcategorías de gastos e ingresos.
            </p>
          </div>
          <ProfileMenu />
        </header>

        <div className="mb-4 flex items-center justify-end">
          <button
            type="button"
            onClick={openCreateRoot}
            className={
              showCreateForm
                ? 'monei-btn-secondary px-4 py-2.5 text-sm'
                : 'monei-btn-primary px-4 py-2.5 text-sm'
            }
          >
            {showCreateForm ? 'Cerrar formulario' : '+ Nueva categoría'}
          </button>
        </div>

        {feedbackBanner ? (
          <div
            role="status"
            aria-live="polite"
            className="mb-4 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm font-medium text-monei-income"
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
          className="mb-5 grid grid-cols-2 gap-1.5 rounded-2xl border border-monei-border bg-monei-elevated p-1.5"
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
                className={`min-h-11 rounded-xl px-4 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                  isSelected
                    ? 'bg-monei-lime text-monei-on-lime shadow-[var(--monei-shadow-lime)]'
                    : 'text-monei-muted hover:bg-monei-border hover:text-monei-text'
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
            <div role="status" aria-live="polite" className="monei-card space-y-3 p-5">
              <div className="flex items-center gap-2.5">
                <span
                  aria-hidden="true"
                  className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
                />
                <p className="text-base font-semibold text-monei-text">
                  Cargando tus categorías…
                </p>
              </div>
              <p className="text-sm text-monei-muted">Consultando tus categorías disponibles.</p>
              <div aria-hidden="true" className="space-y-2 pt-1">
                <div className="h-3 w-3/4 animate-pulse rounded-full bg-monei-elevated" />
                <div className="h-3 w-1/2 animate-pulse rounded-full bg-monei-elevated" />
              </div>
            </div>
          ) : categoriesQuery.isError ? (
            <div role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
              <div className="space-y-1">
                <p className="text-base font-semibold text-monei-text">
                  No pudimos cargar tus categorías
                </p>
                <p className="text-sm text-monei-muted">Revisa tu conexión e intenta de nuevo.</p>
              </div>
              <button
                type="button"
                onClick={() => void categoriesQuery.refetch()}
                disabled={categoriesQuery.isFetching}
                className="monei-btn-primary w-full px-4 py-3 text-base"
              >
                {categoriesQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
              </button>
            </div>
          ) : categories.length === 0 ? (
            <div className="rounded-[24px] border-2 border-dashed border-monei-border-strong bg-monei-surface/60 p-6 text-center">
              <p className="text-base font-semibold text-monei-text">
                No tienes categorías en esta pestaña
              </p>
              <p className="mt-1 text-sm text-monei-muted">
                Tus categorías predeterminadas aparecerán aquí cuando estén disponibles.
              </p>
            </div>
          ) : (
            <ul className="space-y-3">
              {categories.map((category) => {
                const isExpanded = expandedIds.includes(category.id);
                const subCount = category.children.length;

                return (
                  <li key={category.id} className="monei-card overflow-hidden">
                    <button
                      type="button"
                      aria-expanded={isExpanded}
                      aria-controls={`subcategories-${category.id}`}
                      onClick={() => toggleExpanded(category.id)}
                      className="flex min-h-16 w-full items-center justify-between gap-3 p-4 text-left transition hover:bg-white/3 focus-visible:outline-2 focus-visible:outline-offset-[-2px] focus-visible:outline-monei-lime"
                    >
                      <div className="flex min-w-0 items-center gap-3">
                        <span
                          data-testid={`category-color-${category.id}`}
                          style={{ backgroundColor: category.color }}
                          className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white ring-2 ring-white/10"
                        >
                          <CategoryIcon icon={category.icon} className="h-5 w-5" />
                        </span>
                        <div className="min-w-0">
                          <p className="truncate text-base font-semibold text-monei-text">
                            {category.name}
                          </p>
                          <p className="text-xs text-monei-muted">
                            {category.type === 'EXPENSE' ? 'Gasto' : 'Ingreso'}
                            {subCount > 0
                              ? ` · ${subCount} ${subCount === 1 ? 'subcategoría' : 'subcategorías'}`
                              : ''}
                          </p>
                        </div>
                      </div>
                      <div className="flex shrink-0 items-center gap-2">
                        {category.isDefault ? (
                          <span className="inline-flex items-center rounded-full border border-monei-border-strong bg-monei-elevated px-2.5 py-0.5 text-xs font-semibold text-monei-muted">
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
                          className={`h-5 w-5 text-monei-muted transition-transform ${
                            isExpanded ? 'rotate-180' : ''
                          }`}
                        >
                          <path d="m6 9 6 6 6-6" />
                        </svg>
                      </div>
                    </button>

                    <div className="flex flex-wrap items-center justify-end gap-2 border-t border-monei-border px-4 py-2">
                      <button
                        type="button"
                        aria-label={`Editar ${category.name}`}
                        onClick={() => openEditForm(category)}
                        className="inline-flex min-h-11 items-center justify-center rounded-2xl px-3 text-sm font-semibold text-monei-lime transition hover:bg-monei-lime/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                      >
                        Editar
                      </button>
                      {!category.isDefault ? (
                        <button
                          type="button"
                          aria-label={`Eliminar ${category.name}`}
                          onClick={() => openDeleteDialog(category)}
                          className="inline-flex min-h-11 items-center justify-center rounded-2xl px-3 text-sm font-semibold text-monei-expense transition hover:bg-monei-expense/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-expense"
                        >
                          Eliminar
                        </button>
                      ) : null}
                    </div>

                    {isExpanded ? (
                      <div
                        id={`subcategories-${category.id}`}
                        className="border-t border-monei-border bg-monei-elevated/55 px-4 py-3"
                      >
                        {subCount === 0 ? (
                          <p className="mb-3 text-sm text-monei-muted">
                            Aún no tiene subcategorías.
                          </p>
                        ) : (
                          <ul className="mb-3 space-y-2">
                            {category.children.map((child) => (
                              <li
                                key={child.id}
                                className="flex items-center justify-between gap-2 rounded-2xl border border-monei-border bg-monei-surface px-3.5 py-2.5"
                              >
                                <div className="flex min-w-0 items-center gap-3">
                                  <span
                                    data-testid={`category-color-${child.id}`}
                                    style={{ backgroundColor: child.color }}
                                    className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-white ring-2 ring-white/10"
                                  >
                                    <CategoryIcon icon={child.icon} className="h-4 w-4" />
                                  </span>
                                  <span className="truncate text-sm font-medium text-monei-text">
                                    {child.name}
                                  </span>
                                </div>
                                <div className="flex shrink-0 items-center gap-1">
                                  <button
                                    type="button"
                                    aria-label={`Editar ${child.name}`}
                                    onClick={() => openEditForm(child)}
                                    className="inline-flex min-h-11 items-center justify-center rounded-xl px-2.5 text-xs font-semibold text-monei-lime transition hover:bg-monei-lime/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                                  >
                                    Editar
                                  </button>
                                  <button
                                    type="button"
                                    aria-label={`Eliminar ${child.name}`}
                                    onClick={() => openDeleteDialog(child)}
                                    className="inline-flex min-h-11 items-center justify-center rounded-xl px-2.5 text-xs font-semibold text-monei-expense transition hover:bg-monei-expense/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-expense"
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
                          className="inline-flex min-h-11 w-full items-center justify-center rounded-2xl border border-monei-lime/40 bg-monei-lime/10 px-4 py-2 text-sm font-semibold text-monei-lime transition hover:bg-monei-lime/18 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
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
