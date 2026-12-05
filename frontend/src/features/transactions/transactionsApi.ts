import { apiFetch } from '../../shared/api/httpClient';
import { type CurrencyCode } from '../accounts/accountsApi';
import { type TagItem } from '../tags/tagsApi';
import {
  buildTransactionsQueryParams,
  type TransactionFilters,
} from './transactionFilters';

export type TransactionType = 'EXPENSE' | 'INCOME' | 'TRANSFER';
export type TransactionSource = 'APP' | 'WHATSAPP' | 'RECURRING' | 'IMPORT';

export interface CreateTransactionPayload {
  type: TransactionType;
  amount: string;
  accountId: number;
  toAccountId?: number;
  categoryId?: number;
  occurredOn: string;
  note?: string;
  tags?: string[];
}

export interface TransactionItem {
  id: number;
  type: TransactionType;
  accountId: number;
  accountName: string | null;
  accountBalance: number | null;
  toAccountId: number | null;
  toAccountName: string | null;
  toAccountBalance: number | null;
  categoryId: number | null;
  categoryName: string | null;
  categoryColor: string | null;
  categoryIcon: string | null;
  amount: number;
  currency: CurrencyCode;
  occurredOn: string;
  note: string | null;
  source: TransactionSource;
  tags: TagItem[];
  createdAt: string | null;
  accountArchived?: boolean | null;
  toAccountArchived?: boolean | null;
  categoryParentId?: number | null;
  categoryParentName?: string | null;
}

export interface TransactionTotals {
  income: number;
  expense: number;
  net: number;
}

export interface PagedTransactionsResponse {
  content: TransactionItem[];
  page: number;
  size: number;
  totalElements: number;
  hasNext: boolean;
  totals?: TransactionTotals;
}

export const TRANSACTIONS_QUERY_KEY = ['transactions'] as const;

export function getTodayBogotaDate(): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Bogota',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
}

export function getMaxFutureBogotaDate(): string {
  const today = getTodayBogotaDate();
  const [year = 2000, month = 1, day = 1] = today.split('-').map(Number);
  const nextYearDate = new Date(Date.UTC(year + 1, month - 1, day));
  const targetYear = nextYearDate.getUTCFullYear();
  const targetMonth = String(nextYearDate.getUTCMonth() + 1).padStart(2, '0');
  const targetDay = String(nextYearDate.getUTCDate()).padStart(2, '0');
  return `${targetYear}-${targetMonth}-${targetDay}`;
}

export async function createTransaction(payload: CreateTransactionPayload): Promise<TransactionItem> {
  return apiFetch<TransactionItem>('/api/v1/transactions', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export async function getTransaction(id: number): Promise<TransactionItem> {
  return apiFetch<TransactionItem>(`/api/v1/transactions/${id}`);
}

export async function updateTransaction(
  id: number,
  payload: CreateTransactionPayload,
): Promise<TransactionItem> {
  return apiFetch<TransactionItem>(`/api/v1/transactions/${id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export async function deleteTransaction(id: number): Promise<void> {
  return apiFetch<void>(`/api/v1/transactions/${id}`, {
    method: 'DELETE',
  });
}

export async function listTransactions(
  page = 0,
  size = 20,
  filters?: TransactionFilters,
): Promise<PagedTransactionsResponse> {
  const query = buildTransactionsQueryParams(page, size, filters);
  return apiFetch<PagedTransactionsResponse>(`/api/v1/transactions?${query}`);
}
