import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useMemo, type ReactNode } from 'react';
import { formatIsoDate } from '../../shared/date/formatDate';
import { formatMoney } from '../../shared/money/formatMoney';
import type { CurrencyCode } from '../accounts/accountsApi';
import { useAuth } from '../auth/useAuth';
import { STATS_QUERY_KEY } from '../stats/statsApi';
import {
  type DateFormatOption,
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
      void queryClient.invalidateQueries({ queryKey: STATS_QUERY_KEY });
    },
  });

  const { mutateAsync } = updateMutation;
  const { refetch } = settingsQuery;

  const updateSettings = useCallback(
    (payload: UpdateSettingsPayload): Promise<UserSettings> => mutateAsync(payload),
    [mutateAsync],
  );

  const mainCurrency: CurrencyCode = settingsQuery.data?.mainCurrency ?? 'COP';
  const dateFormat: DateFormatOption = settingsQuery.data?.dateFormat ?? 'DD/MM/YYYY';
  const monthStartDay: number = settingsQuery.data?.monthStartDay ?? 1;

  const formatAmount = useCallback(
    (amount: number | string, currencyOverride?: CurrencyCode): string =>
      formatMoney(amount, currencyOverride ?? mainCurrency),
    [mainCurrency],
  );

  const formatDate = useCallback(
    (isoDate: string, formatOverride?: DateFormatOption): string =>
      formatIsoDate(isoDate, formatOverride ?? dateFormat),
    [dateFormat],
  );

  const value = useMemo<SettingsContextValue>(
    () => ({
      settings: settingsQuery.data ?? null,
      mainCurrency,
      dateFormat,
      monthStartDay,
      isLoading: isAuthenticated && settingsQuery.isLoading,
      isError: isAuthenticated && settingsQuery.isError,
      isFetching: settingsQuery.isFetching,
      error: settingsQuery.error,
      refetch,
      updateSettings,
      isUpdating: updateMutation.isPending,
      formatAmount,
      formatDate,
    }),
    [
      settingsQuery.data,
      settingsQuery.isLoading,
      settingsQuery.isError,
      settingsQuery.isFetching,
      settingsQuery.error,
      isAuthenticated,
      mainCurrency,
      dateFormat,
      monthStartDay,
      refetch,
      updateSettings,
      updateMutation.isPending,
      formatAmount,
      formatDate,
    ],
  );

  return <SettingsContext.Provider value={value}>{children}</SettingsContext.Provider>;
}
