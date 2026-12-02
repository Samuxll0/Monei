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
}

export const CATEGORIES_QUERY_KEY = ['categories'] as const;

export async function listCategories(type: CategoryType): Promise<CategoryItem[]> {
  return apiFetch<CategoryItem[]>(`/api/v1/categories?type=${type}`);
}
