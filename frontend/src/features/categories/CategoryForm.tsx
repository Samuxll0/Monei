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
      className="mb-5 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
    >
      <div className="mb-4 flex items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">{title}</h2>
          <p className="text-sm text-slate-600">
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
          className="inline-flex min-h-11 items-center justify-center rounded-xl px-3 text-sm font-semibold text-slate-600 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
        >
          Cancelar
        </button>
      </div>

      <div className="mb-4 flex items-center gap-3 rounded-xl border border-slate-100 bg-slate-50 px-3.5 py-2.5">
        <span
          data-testid="category-preview-badge"
          style={{ backgroundColor: selectedColor }}
          className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl text-white shadow-xs"
        >
          <CategoryIcon icon={selectedIcon} className="h-5 w-5" />
        </span>
        <div className="min-w-0">
          <p className="truncate text-sm font-semibold text-slate-900">
            {watchedName.trim() || 'Vista previa'}
          </p>
          <p className="text-xs text-slate-500">
            {selectedType === 'EXPENSE' ? 'Gasto' : 'Ingreso'}
            {isSubcategory ? ` · Subcategoría de ${parentCategory.name}` : ''}
          </p>
        </div>
      </div>

      {serverError ? (
        <div
          role="alert"
          className="mb-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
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
          <label htmlFor="category-name" className="block text-sm font-medium text-slate-800">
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
            className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
            aria-invalid={errors.name ? 'true' : 'false'}
            {...register('name')}
          />
          {errors.name ? (
            <p role="alert" className="text-sm text-red-700">
              {errors.name.message}
            </p>
          ) : null}
        </div>

        {!hideTypeSelector ? (
          <fieldset className="space-y-2">
            <legend className="block text-sm font-medium text-slate-800">Tipo de categoría</legend>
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
                    className={`min-h-11 rounded-xl border px-4 py-2.5 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 ${
                      isSelected
                        ? 'border-teal-700 bg-teal-50 text-teal-900 shadow-xs'
                        : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100'
                    }`}
                  >
                    {option.label}
                  </button>
                );
              })}
            </div>
            {errors.type ? (
              <p role="alert" className="text-sm text-red-700">
                {errors.type.message}
              </p>
            ) : null}
          </fieldset>
        ) : null}

        <fieldset className="space-y-2">
          <legend className="block text-sm font-medium text-slate-800">Color</legend>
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
                  className={`flex h-11 w-full items-center justify-center rounded-xl text-white transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 ${
                    isSelected
                      ? 'ring-2 ring-slate-900 ring-offset-2'
                      : 'opacity-90 hover:opacity-100'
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
            <p role="alert" className="text-sm text-red-700">
              {errors.color.message}
            </p>
          ) : null}
        </fieldset>

        <fieldset className="space-y-2">
          <legend className="block text-sm font-medium text-slate-800">Ícono</legend>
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
                  className={`flex min-h-11 flex-col items-center justify-center gap-1 rounded-xl border p-2 text-xs font-medium transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 ${
                    isSelected
                      ? 'border-teal-700 bg-teal-50 text-teal-900 shadow-xs'
                      : 'border-slate-200 bg-slate-50 text-slate-700 hover:bg-slate-100'
                  }`}
                >
                  <CategoryIcon icon={iconOption.value} className="h-5 w-5" />
                </button>
              );
            })}
          </div>
          {errors.icon ? (
            <p role="alert" className="text-sm text-red-700">
              {errors.icon.message}
            </p>
          ) : null}
        </fieldset>

        <button
          type="submit"
          disabled={isSubmitting}
          className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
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
