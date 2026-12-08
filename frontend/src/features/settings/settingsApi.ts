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
  tutorialCompleted: boolean;
}

export interface UpdateSettingsPayload {
  mainCurrency?: CurrencyCode;
  dateFormat?: DateFormatOption;
  monthStartDay?: number;
  theme?: ThemeOption;
  tutorialCompleted?: boolean;
  onboardingCompleted?: boolean;
}

export interface CurrencyOption {
  code: CurrencyCode;
  label: string;
  description: string;
}

export interface DateFormatChoice {
  value: DateFormatOption;
  label: string;
  description: string;
}

export interface ThemeChoice {
  value: ThemeOption;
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

export const DATE_FORMAT_OPTIONS: readonly DateFormatChoice[] = [
  {
    value: 'DD/MM/YYYY',
    label: 'Día / Mes / Año',
    description: 'Formato tradicional en español (DD/MM/YYYY).',
  },
  {
    value: 'MM/DD/YYYY',
    label: 'Mes / Día / Año',
    description: 'Formato con el mes primero (MM/DD/YYYY).',
  },
  {
    value: 'YYYY-MM-DD',
    label: 'Año - Mes - Día',
    description: 'Formato numérico ISO ordenado (YYYY-MM-DD).',
  },
] as const;

export const THEME_OPTIONS: readonly ThemeChoice[] = [
  {
    value: 'LIGHT',
    label: 'Claro',
    description: 'Fondo luminoso ideal para usar de día.',
  },
  {
    value: 'DARK',
    label: 'Oscuro',
    description: 'Superficies oscuras de alto contraste.',
  },
  {
    value: 'SYSTEM',
    label: 'Automático (sistema)',
    description: 'Sigue la apariencia clara u oscura de tu dispositivo.',
  },
] as const;

export const MONTH_START_DAYS: readonly number[] = Array.from(
  { length: 28 },
  (_, index) => index + 1,
);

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
