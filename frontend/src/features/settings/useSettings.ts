import { createContext, useContext } from 'react';
import type { CurrencyCode } from '../accounts/accountsApi';
import type { DateFormatOption, ThemeOption, UpdateSettingsPayload, UserSettings } from './settingsApi';

export interface SettingsContextValue {
  settings: UserSettings | null;
  mainCurrency: CurrencyCode;
  dateFormat: DateFormatOption;
  monthStartDay: number;
  theme: ThemeOption;
  tutorialCompleted: boolean;
  onboardingCompleted: boolean;
  isLoading: boolean;
  isError: boolean;
  isFetching: boolean;
  error: unknown;
  refetch: () => Promise<unknown>;
  updateSettings: (payload: UpdateSettingsPayload) => Promise<UserSettings>;
  isUpdating: boolean;
  formatAmount: (amount: number | string, currencyOverride?: CurrencyCode) => string;
  formatDate: (isoDate: string, formatOverride?: DateFormatOption) => string;
}

export const SettingsContext = createContext<SettingsContextValue | null>(null);

export function useSettings(): SettingsContextValue {
  const context = useContext(SettingsContext);
  if (!context) {
    throw new Error('useSettings debe utilizarse dentro de SettingsProvider.');
  }
  return context;
}

export function useOptionalSettings(): SettingsContextValue | null {
  return useContext(SettingsContext);
}
