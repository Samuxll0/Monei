import { type CategoryItem } from './categoriesApi';

interface CategorySelectorProps {
  categories: readonly CategoryItem[];
  selectedCategoryId: number | null;
  onChange: (categoryId: number | null) => void;
  label?: string;
  error?: string;
  disabled?: boolean;
}

export function CategorySelector({
  categories,
  selectedCategoryId,
  onChange,
  label = 'Categoría',
  error,
  disabled = false,
}: CategorySelectorProps) {
  const selectedRoot = categories.find(
    (category) =>
      category.id === selectedCategoryId ||
      category.children.some((child) => child.id === selectedCategoryId),
  );

  const selectedParentId = selectedRoot ? String(selectedRoot.id) : '';
  const subcategories = selectedRoot?.children ?? [];
  const selectedSubcategoryId =
    selectedRoot && selectedRoot.children.some((child) => child.id === selectedCategoryId)
      ? String(selectedCategoryId)
      : '';

  return (
    <div className="space-y-3">
      <div className="space-y-1.5">
        <label htmlFor="category-selector" className="block text-sm font-medium text-monei-text">
          {label}
        </label>
        <select
          id="category-selector"
          disabled={disabled}
          value={selectedParentId}
          aria-invalid={error ? 'true' : 'false'}
          onChange={(event) => {
            const value = event.target.value;
            onChange(value === '' ? null : Number(value));
          }}
          className="monei-input px-4 py-2.5 text-base"
        >
          <option value="" className="bg-monei-elevated text-monei-text">
            Selecciona una categoría
          </option>
          {categories.map((category) => (
            <option
              key={category.id}
              value={category.id}
              className="bg-monei-elevated text-monei-text"
            >
              {category.name}
            </option>
          ))}
        </select>
        {error ? (
          <p role="alert" className="text-sm text-monei-expense">
            {error}
          </p>
        ) : null}
      </div>

      {subcategories.length > 0 ? (
        <div className="space-y-1.5">
          <label
            htmlFor="subcategory-selector"
            className="block text-sm font-medium text-monei-text"
          >
            Subcategoría (opcional)
          </label>
          <select
            id="subcategory-selector"
            disabled={disabled}
            value={selectedSubcategoryId}
            onChange={(event) => {
              const value = event.target.value;
              if (value === '') {
                onChange(selectedRoot ? selectedRoot.id : null);
              } else {
                onChange(Number(value));
              }
            }}
            className="monei-input px-4 py-2.5 text-base"
          >
            <option value="" className="bg-monei-elevated text-monei-text">
              Sin subcategoría
            </option>
            {subcategories.map((child) => (
              <option
                key={child.id}
                value={child.id}
                className="bg-monei-elevated text-monei-text"
              >
                {child.name}
              </option>
            ))}
          </select>
        </div>
      ) : null}
    </div>
  );
}
