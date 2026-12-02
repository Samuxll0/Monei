import { apiFetch } from '../../shared/api/httpClient';

export interface TagItem {
  id: number;
  name: string;
}

export const TAGS_QUERY_KEY = ['tags'] as const;
export const MAX_TAGS_PER_TRANSACTION = 10;
export const MAX_TAG_LENGTH = 30;

export function normalizeTagInput(raw: string): string {
  return raw.replace(/#/g, '').trim().toLowerCase();
}

export function tagComparisonKey(raw: string): string {
  return normalizeTagInput(raw)
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '');
}

export async function listTags(query?: string): Promise<TagItem[]> {
  const trimmed = query ? normalizeTagInput(query) : '';
  const path = trimmed
    ? `/api/v1/tags?q=${encodeURIComponent(trimmed)}`
    : '/api/v1/tags';
  return apiFetch<TagItem[]>(path);
}
