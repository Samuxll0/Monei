import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useMemo, type ReactNode } from 'react';
import { formatMoney } from '../../shared/money/formatMoney';
import type { CurrencyCode } from '../accounts/accountsApi';
import { useAuth } from '../auth/useAuth';
import {
  getUserSettings,
  SETTINGS_QUERY_KEY,
  updateUserSettings,
  type UpdateSettingsPayload,
  type UserSettings,
} from './settingsApi';
import { SettingsContext, type SettingsContextValue } from './useSettings';

export function SettingsProvider({ children }: { children: ReactNode }) {
  const { isAuthenticated } = useAuth();
  const queryClient = useQueryClient();

  const settingsQuery = useQuery({
    queryKey: SETTINGS_QUERY_KEY,
    queryFn: getUserSettings,
    enabled: isAuthenticated,
  });

  const updateMutation = useMutation({
    mutationFn: updateUserSettings,
    onSuccess: (updated) => {
      queryClient.setQueryData(SETTINGS_QUERY_KEY, updated);
    },
  });

  const { mutateAsync } = updateMutation;
  const { refetch } = settingsQuery;

  const updateSettings = useCallback(
    (payload: UpdateSettingsPayload): Promise<UserSettings> => mutateAsync(payload),
    [mutateAsync],
  );

  const mainCurrency: CurrencyCode = settingsQuery.data?.mainCurrency ?? 'COP';

  const formatAmount = useCallback(
    (amount: number | string, currencyOverride?: CurrencyCode): string =>
      formatMoney(amount, currencyOverride ?? mainCurrency),
    [mainCurrency],
  );

  const value = useMemo<SettingsContextValue>(
    () => ({
      settings: settingsQuery.data ?? null,
      mainCurrency,
      isLoading: isAuthenticated && settingsQuery.isLoading,
      isError: isAuthenticated && settingsQuery.isError,
      isFetching: settingsQuery.isFetching,
      error: settingsQuery.error,
      refetch,
      updateSettings,
      isUpdating: updateMutation.isPending,
      formatAmount,
    }),
    [
      settingsQuery.data,
      settingsQuery.isLoading,
      settingsQuery.isError,
      settingsQuery.isFetching,
      settingsQuery.error,
      isAuthenticated,
      mainCurrency,
      refetch,
      updateSettings,
      updateMutation.isPending,
      formatAmount,
    ],
  );

  return <SettingsContext.Provider value={value}>{children}</SettingsContext.Provider>;
}
