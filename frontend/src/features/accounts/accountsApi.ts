import { apiFetch } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';

export type AccountType = 'CASH' | 'BANK' | 'DIGITAL_WALLET' | 'CARD';

export type CurrencyCode = 'COP' | 'USD' | 'EUR';

export interface AccountItem {
  id: number;
  name: string;
  type: AccountType;
  currency: CurrencyCode;
  initialBalance: number;
  archived: boolean;
  isDefault: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AccountWithBalance extends AccountItem {
  balance: number;
  hasTransactions: boolean;
}

export interface DeleteAccountResult {
  archived: boolean;
}

export interface AccountSummary {
  totalBalance: number;
  currency: CurrencyCode;
  hasMultipleCurrencies: boolean;
  warning: string | null;
}

export interface AccountsListResponse {
  accounts: AccountWithBalance[];
  summary: AccountSummary;
}

export interface CreateAccountPayload {
  name: string;
  type: AccountType;
  initialBalance: string;
}

export interface UpdateAccountPayload {
  name: string;
  type: AccountType;
}

export const ACCOUNTS_QUERY_KEY = ['accounts'] as const;
export const ACCOUNTS_ARCHIVED_QUERY_KEY = ['accounts', 'archived'] as const;

export const ACCOUNT_TYPES: ReadonlyArray<{
  value: AccountType;
  label: string;
  description: string;
}> = [
  { value: 'CASH', label: 'Efectivo', description: 'Billetes y monedas' },
  { value: 'BANK', label: 'Banco', description: 'Cuenta bancaria' },
  { value: 'DIGITAL_WALLET', label: 'Billetera digital', description: 'Nequi, Daviplata u otra' },
  { value: 'CARD', label: 'Tarjeta', description: 'Crédito o débito' },
];

const ACCOUNT_TYPE_LABELS: Record<AccountType, string> = {
  CASH: 'Efectivo',
  BANK: 'Banco',
  DIGITAL_WALLET: 'Billetera digital',
  CARD: 'Tarjeta',
};

export function getAccountTypeLabel(type: AccountType): string {
  return ACCOUNT_TYPE_LABELS[type];
}

export async function listAccounts(includeArchived = false): Promise<AccountsListResponse> {
  const path = includeArchived ? '/api/v1/accounts?includeArchived=true' : '/api/v1/accounts';
  return apiFetch<AccountsListResponse>(path);
}

export async function createAccount(payload: CreateAccountPayload): Promise<AccountItem> {
  return apiFetch<AccountItem>('/api/v1/accounts', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(payload),
  });
}

export async function updateAccount(
  id: number,
  payload: UpdateAccountPayload,
): Promise<AccountWithBalance> {
  return apiFetch<AccountWithBalance>(`/api/v1/accounts/${id}`, {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(payload),
  });
}

export async function deleteAccount(id: number): Promise<DeleteAccountResult> {
  const result = await apiFetch<DeleteAccountResult | undefined>(`/api/v1/accounts/${id}`, {
    method: 'DELETE',
  });
  return { archived: result?.archived ?? false };
}

export async function unarchiveAccount(id: number): Promise<AccountWithBalance> {
  return apiFetch<AccountWithBalance>(`/api/v1/accounts/${id}/unarchive`, {
    method: 'POST',
  });
}

export async function setDefaultAccount(id: number): Promise<AccountWithBalance> {
  return apiFetch<AccountWithBalance>(`/api/v1/accounts/${id}/default`, {
    method: 'POST',
  });
}

export function formatCurrency(amount: number | string, currency: CurrencyCode = 'COP'): string {
  return formatMoney(amount, currency);
}
