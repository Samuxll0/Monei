import { apiFetch } from '../../shared/api/httpClient';
import type { CurrencyCode } from '../accounts/accountsApi';

export const SETTINGS_QUERY_KEY = ['settings'] as const;

export type DateFormatOption = 'DD/MM/YYYY' | 'MM/DD/YYYY' | 'YYYY-MM-DD';
export type ThemeOption = 'LIGHT' | 'DARK' | 'SYSTEM';

export interface UserSettings {
  mainCurrency: CurrencyCode;
  dateFormat: DateFormatOption;
  monthStartDay: number;
  theme: ThemeOption;
  onboardingCompleted: boolean;
}

export interface UpdateSettingsPayload {
  mainCurrency?: CurrencyCode;
}

export interface CurrencyOption {
  code: CurrencyCode;
  label: string;
  description: string;
}

export const CURRENCY_OPTIONS: readonly CurrencyOption[] = [
  {
    code: 'COP',
    label: 'Peso colombiano (COP)',
    description: 'Ideal para registrar tus gastos e ingresos en pesos.',
  },
  {
    code: 'USD',
    label: 'Dólar estadounidense (USD)',
    description: 'Muestra tus montos con formato en dólares.',
  },
  {
    code: 'EUR',
    label: 'Euro (EUR)',
    description: 'Muestra tus montos con formato en euros.',
  },
] as const;

export function getUserSettings(): Promise<UserSettings> {
  return apiFetch<UserSettings>('/api/v1/settings');
}

export function updateUserSettings(payload: UpdateSettingsPayload): Promise<UserSettings> {
  return apiFetch<UserSettings>('/api/v1/settings', {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}
