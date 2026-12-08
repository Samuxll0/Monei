import { apiFetch } from '../../shared/api/httpClient';

export type CategoryType = 'EXPENSE' | 'INCOME';

export interface CategoryItem {
  id: number;
  name: string;
  type: CategoryType;
  color: string;
  icon: string;
  parentId: number | null;
  isDefault: boolean;
  transactionCount: number;
  children: CategoryItem[];
}

export interface CreateCategoryPayload {
  name: string;
  type?: CategoryType;
  color: string;
  icon: string;
  parentId?: number | null;
}

export interface UpdateCategoryPayload {
  name: string;
  color: string;
  icon: string;
}

export interface CategoryColorOption {
  value: string;
  label: string;
}

export interface CategoryIconOption {
  value: string;
  label: string;
}

export const CATEGORY_COLORS: readonly CategoryColorOption[] = [
  { value: '#F97316', label: 'Naranja' },
  { value: '#3B82F6', label: 'Azul' },
  { value: '#8B5CF6', label: 'Violeta' },
  { value: '#EF4444', label: 'Rojo' },
  { value: '#EC4899', label: 'Rosa' },
  { value: '#64748B', label: 'Gris pizarra' },
  { value: '#10B981', label: 'Esmeralda' },
  { value: '#14B8A6', label: 'Turquesa' },
  { value: '#D97706', label: 'Ámbar' },
  { value: '#0284C7', label: 'Azul cielo' },
  { value: '#4F46E5', label: 'Índigo' },
  { value: '#16A34A', label: 'Verde' },
];

export const CATEGORY_ICONS: readonly CategoryIconOption[] = [
  { value: 'utensils', label: 'Comida' },
  { value: 'car', label: 'Transporte' },
  { value: 'home', label: 'Vivienda' },
  { value: 'heart-pulse', label: 'Salud' },
  { value: 'film', label: 'Entretenimiento' },
  { value: 'ellipsis', label: 'Otros' },
  { value: 'briefcase', label: 'Trabajo' },
  { value: 'wallet', label: 'Billetera' },
  { value: 'coffee', label: 'Café' },
  { value: 'shopping-bag', label: 'Compras' },
  { value: 'graduation-cap', label: 'Educación' },
  { value: 'plane', label: 'Viajes' },
  { value: 'gift', label: 'Regalos' },
  { value: 'dumbbell', label: 'Deporte' },
  { value: 'smartphone', label: 'Tecnología' },
  { value: 'piggy-bank', label: 'Ahorro' },
];

export const CATEGORIES_QUERY_KEY = ['categories'] as const;

export async function listCategories(type: CategoryType): Promise<CategoryItem[]> {
  return apiFetch<CategoryItem[]>(`/api/v1/categories?type=${type}`);
}

export async function createCategory(
  payload: CreateCategoryPayload,
): Promise<CategoryItem> {
  return apiFetch<CategoryItem>('/api/v1/categories', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(payload),
  });
}

export async function updateCategory(
  id: number,
  payload: UpdateCategoryPayload,
): Promise<CategoryItem> {
  return apiFetch<CategoryItem>(`/api/v1/categories/${id}`, {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(payload),
  });
}

export interface ReplacementCategoryOption {
  id: number;
  label: string;
}

export function buildReplacementOptions(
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

export async function deleteCategory(id: number, reassignTo?: number | null): Promise<void> {
  const path =
    reassignTo != null
      ? `/api/v1/categories/${id}?reassignTo=${reassignTo}`
      : `/api/v1/categories/${id}`;
  await apiFetch<void>(path, {
    method: 'DELETE',
  });
}
