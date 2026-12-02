import { apiFetch } from '../../shared/api/httpClient';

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

export interface CreateAccountPayload {
  name: string;
  type: AccountType;
  initialBalance: string;
}

export const ACCOUNTS_SESSION_QUERY_KEY = ['accounts', 'session'] as const;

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

export async function createAccount(payload: CreateAccountPayload): Promise<AccountItem> {
  return apiFetch<AccountItem>('/api/v1/accounts', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(payload),
  });
}

export function formatCurrency(amount: number | string, currency: CurrencyCode = 'COP'): string {
  const numericValue = typeof amount === 'number' ? amount : Number(amount);
  return new Intl.NumberFormat('es-CO', {
    style: 'currency',
    currency,
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(Number.isFinite(numericValue) ? numericValue : 0);
}
