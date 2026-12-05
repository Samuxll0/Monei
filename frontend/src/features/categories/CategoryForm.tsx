import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect } from 'react';
import { useForm } from 'react-hook-form';
import { CategoryIcon } from './CategoryIcon';
import {
  CATEGORY_COLORS,
  CATEGORY_ICONS,
  type CategoryItem,
  type CategoryType,
  type CreateCategoryPayload,
} from './categoriesApi';
import { createCategorySchema, type CreateCategoryFormValues } from './categorySchema';

interface CategoryFormProps {
  defaultType: CategoryType;
  parentCategory?: Pick<CategoryItem, 'id' | 'name' | 'type' | 'color' | 'icon'> | null;
  editingCategory?: Pick<
    CategoryItem,
    'id' | 'name' | 'type' | 'color' | 'icon' | 'parentId'
  > | null;
  onSubmitCategory: (payload: CreateCategoryPayload) => Promise<void>;
  onCancel: () => void;
  serverError: string | null;
  isSubmitting: boolean;
}

const CATEGORY_TYPE_OPTIONS: ReadonlyArray<{ value: CategoryType; label: string }> = [
  { value: 'EXPENSE', label: 'Gasto' },
  { value: 'INCOME', label: 'Ingreso' },
];

export function CategoryForm({
  defaultType,
  parentCategory = null,
  editingCategory = null,
  onSubmitCategory,
  onCancel,
  serverError,
  isSubmitting,
}: CategoryFormProps) {
  const isEdit = editingCategory !== null;
  const isSubcategory = !isEdit && parentCategory !== null;
  const hideTypeSelector = isEdit || isSubcategory;

  const fallbackName = editingCategory?.name ?? '';
  const fallbackType = editingCategory?.type ?? parentCategory?.type ?? defaultType;
  const fallbackColor =
    editingCategory?.color ?? parentCategory?.color ?? CATEGORY_COLORS[0]?.value ?? '#F97316';
  const fallbackIcon =
    editingCategory?.icon ?? parentCategory?.icon ?? CATEGORY_ICONS[8]?.value ?? 'coffee';

  const {
    register,
    watch,
    setValue,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<CreateCategoryFormValues>({
    resolver: zodResolver(createCategorySchema),
    defaultValues: {
      name: fallbackName,
      type: fallbackType,
      color: fallbackColor,
      icon: fallbackIcon,
    },
  });

  useEffect(() => {
    reset({
      name: editingCategory?.name ?? '',
      type: editingCategory?.type ?? parentCategory?.type ?? defaultType,
      color:
        editingCategory?.color ??
        parentCategory?.color ??
        CATEGORY_COLORS[0]?.value ??
        '#F97316',
      icon:
        editingCategory?.icon ?? parentCategory?.icon ?? CATEGORY_ICONS[8]?.value ?? 'coffee',
    });
  }, [defaultType, editingCategory, parentCategory, reset]);

  const watchedName = watch('name');
  const selectedType = watch('type');
  const selectedColor = watch('color');
  const selectedIcon = watch('icon');

  const onValidSubmit = async (values: CreateCategoryFormValues) => {
    try {
      if (editingCategory) {
        await onSubmitCategory({
          name: values.name.trim(),
          color: values.color,
          icon: values.icon,
        });
      } else if (parentCategory) {
        await onSubmitCategory({
          name: values.name.trim(),
          color: values.color,
          icon: values.icon,
          parentId: parentCategory.id,
        });
      } else {
        await onSubmitCategory({
          name: values.name.trim(),
          type: values.type,
          color: values.color,
          icon: values.icon,
        });
      }
      if (!editingCategory) {
        reset({
          name: '',
          type: parentCategory?.type ?? values.type,
          color: parentCategory?.color ?? CATEGORY_COLORS[0]?.value ?? '#F97316',
          icon: parentCategory?.icon ?? CATEGORY_ICONS[8]?.value ?? 'coffee',
        });
      }
    } catch {
      // El estado de error de servidor se gestiona y muestra en serverError.
    }
  };

  const regionLabel = isEdit
    ? editingCategory.parentId !== null
      ? 'Editar subcategoría'
      : 'Editar categoría'
    : isSubcategory
      ? 'Crear subcategoría'
      : 'Crear categoría';

  const title = isEdit
    ? editingCategory.parentId !== null
      ? 'Editar subcategoría'
      : 'Editar categoría'
    : isSubcategory
      ? 'Nueva subcategoría'
      : 'Nueva categoría';

  return (
    <section
      aria-label={regionLabel}
      className="mb-5 monei-card-elevated p-5"
    >
      <div className="mb-4 flex items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-monei-text">{title}</h2>
          <p className="text-sm text-monei-muted">
            {isEdit
              ? 'Actualiza nombre, color o ícono sin alterar tus movimientos.'
              : isSubcategory
                ? `Dentro de ${parentCategory.name} (${parentCategory.type === 'EXPENSE' ? 'Gasto' : 'Ingreso'}). Hereda el tipo de su categoría padre.`
                : 'Elige nombre, tipo, color e ícono para reconocerla al instante.'}
          </p>
        </div>
        <button
          type="button"
          onClick={onCancel}
          className="inline-flex min-h-11 items-center justify-center rounded-2xl px-3.5 text-sm font-semibold text-monei-muted transition hover:bg-white/5 hover:text-monei-text focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
        >
          Cancelar
        </button>
      </div>

      <div className="mb-4 flex items-center gap-3 rounded-2xl border border-monei-border bg-monei-surface px-3.5 py-3">
        <span
          data-testid="category-preview-badge"
          style={{ backgroundColor: selectedColor }}
          className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white ring-2 ring-white/10"
        >
          <CategoryIcon icon={selectedIcon} className="h-5 w-5" />
        </span>
        <div className="min-w-0">
          <p className="truncate text-sm font-semibold text-monei-text">
            {watchedName.trim() || 'Vista previa'}
          </p>
          <p className="text-xs text-monei-muted">
            {selectedType === 'EXPENSE' ? 'Gasto' : 'Ingreso'}
            {isSubcategory ? ` · Subcategoría de ${parentCategory.name}` : ''}
          </p>
        </div>
      </div>

      {serverError ? (
        <div
          role="alert"
          className="mb-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
        >
          {serverError}
        </div>
      ) : null}

      <form
        noValidate
        aria-busy={isSubmitting}
        onSubmit={handleSubmit(onValidSubmit)}
        className="space-y-5"
      >
        <div className="space-y-1.5">
          <label htmlFor="category-name" className="block text-sm font-medium text-monei-text">
            {isSubcategory || (isEdit && editingCategory.parentId !== null)
              ? 'Nombre de la subcategoría'
              : 'Nombre de la categoría'}
          </label>
          <input
            id="category-name"
            type="text"
            maxLength={40}
            placeholder={
              isSubcategory ? 'Ej. Mercado, Restaurantes' : 'Ej. Café, Gimnasio, Freelance'
            }
            className="monei-input px-3.5 py-2.5 text-base"
            aria-invalid={errors.name ? 'true' : 'false'}
            {...register('name')}
          />
          {errors.name ? (
            <p role="alert" className="text-sm text-monei-expense">
              {errors.name.message}
            </p>
          ) : null}
        </div>

        {!hideTypeSelector ? (
          <fieldset className="space-y-2">
            <legend className="block text-sm font-medium text-monei-text">Tipo de categoría</legend>
            <div className="grid grid-cols-2 gap-3">
              {CATEGORY_TYPE_OPTIONS.map((option) => {
                const isSelected = selectedType === option.value;
                return (
                  <button
                    key={option.value}
                    type="button"
                    aria-pressed={isSelected}
                    onClick={() =>
                      setValue('type', option.value, {
                        shouldValidate: true,
                        shouldDirty: true,
                      })
                    }
                    className={`min-h-11 rounded-2xl border px-4 py-2.5 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                      isSelected
                        ? 'border-monei-lime bg-monei-lime/15 text-monei-lime'
                        : 'border-monei-border bg-monei-surface text-monei-muted hover:border-monei-border-strong hover:text-monei-text'
                    }`}
                  >
                    {option.label}
                  </button>
                );
              })}
            </div>
            {errors.type ? (
              <p role="alert" className="text-sm text-monei-expense">
                {errors.type.message}
              </p>
            ) : null}
          </fieldset>
        ) : null}

        <fieldset className="space-y-2">
          <legend className="block text-sm font-medium text-monei-text">Color</legend>
          <div className="grid grid-cols-6 gap-2.5">
            {CATEGORY_COLORS.map((colorOption) => {
              const isSelected = selectedColor === colorOption.value;
              return (
                <button
                  key={colorOption.value}
                  type="button"
                  aria-label={`Color ${colorOption.label}`}
                  aria-pressed={isSelected}
                  style={{ backgroundColor: colorOption.value }}
                  onClick={() =>
                    setValue('color', colorOption.value, {
                      shouldValidate: true,
                      shouldDirty: true,
                    })
                  }
                  className={`flex h-11 w-full items-center justify-center rounded-2xl text-white transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                    isSelected
                      ? 'ring-2 ring-monei-lime ring-offset-2 ring-offset-monei-elevated'
                      : 'opacity-85 hover:opacity-100'
                  }`}
                >
                  {isSelected ? (
                    <svg
                      aria-hidden="true"
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth={3}
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="h-5 w-5"
                    >
                      <path d="M20 6 9 17l-5-5" />
                    </svg>
                  ) : null}
                </button>
              );
            })}
          </div>
          {errors.color ? (
            <p role="alert" className="text-sm text-monei-expense">
              {errors.color.message}
            </p>
          ) : null}
        </fieldset>

        <fieldset className="space-y-2">
          <legend className="block text-sm font-medium text-monei-text">Ícono</legend>
          <div className="grid grid-cols-4 gap-2.5">
            {CATEGORY_ICONS.map((iconOption) => {
              const isSelected = selectedIcon === iconOption.value;
              return (
                <button
                  key={iconOption.value}
                  type="button"
                  aria-label={`Ícono ${iconOption.label}`}
                  aria-pressed={isSelected}
                  onClick={() =>
                    setValue('icon', iconOption.value, {
                      shouldValidate: true,
                      shouldDirty: true,
                    })
                  }
                  className={`flex min-h-11 flex-col items-center justify-center gap-1 rounded-2xl border p-2 text-xs font-medium transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                    isSelected
                      ? 'border-monei-lime bg-monei-lime/15 text-monei-lime'
                      : 'border-monei-border bg-monei-surface text-monei-muted hover:border-monei-border-strong hover:bg-monei-elevated hover:text-monei-text'
                  }`}
                >
                  <CategoryIcon icon={iconOption.value} className="h-5 w-5" />
                </button>
              );
            })}
          </div>
          {errors.icon ? (
            <p role="alert" className="text-sm text-monei-expense">
              {errors.icon.message}
            </p>
          ) : null}
        </fieldset>

        <button
          type="submit"
          disabled={isSubmitting}
          className="monei-btn-primary w-full px-4 py-3 text-base"
        >
          {isSubmitting
            ? 'Guardando…'
            : isEdit
              ? 'Guardar cambios'
              : isSubcategory
                ? 'Guardar subcategoría'
                : 'Guardar categoría'}
        </button>
      </form>
    </section>
  );
}
