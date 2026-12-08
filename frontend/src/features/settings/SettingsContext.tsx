import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useMemo, type ReactNode } from 'react';
import { formatIsoDate } from '../../shared/date/formatDate';
import { formatMoney } from '../../shared/money/formatMoney';
import {
  applyThemeToDocument,
  clearStoredTheme,
  readStoredTheme,
  subscribeToSystemThemeChange,
  writeStoredTheme,
} from '../../shared/theme/theme';
import type { CurrencyCode } from '../accounts/accountsApi';
import { useAuth } from '../auth/useAuth';
import { STATS_QUERY_KEY } from '../stats/statsApi';
import {
  type DateFormatOption,
  getUserSettings,
  SETTINGS_QUERY_KEY,
  type ThemeOption,
  updateUserSettings,
  type UpdateSettingsPayload,
  type UserSettings,
} from './settingsApi';
import { SettingsContext, type SettingsContextValue } from './useSettings';

export function SettingsProvider({ children }: { children: ReactNode }) {
  const { isAuthenticated, isRestoring } = useAuth();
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
      writeStoredTheme(updated.theme);
      applyThemeToDocument(updated.theme);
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
  const theme: ThemeOption = settingsQuery.data?.theme ?? readStoredTheme() ?? 'SYSTEM';
  const tutorialCompleted: boolean = settingsQuery.data?.tutorialCompleted ?? false;
  const onboardingCompleted: boolean = settingsQuery.data?.onboardingCompleted ?? false;

  useEffect(() => {
    if (isRestoring) {
      return;
    }

    if (!isAuthenticated) {
      clearStoredTheme();
      applyThemeToDocument('SYSTEM');
      return subscribeToSystemThemeChange(() => {
        applyThemeToDocument('SYSTEM');
      });
    }

    if (settingsQuery.data?.theme) {
      writeStoredTheme(settingsQuery.data.theme);
    }

    applyThemeToDocument(theme);

    if (theme === 'SYSTEM') {
      return subscribeToSystemThemeChange(() => {
        applyThemeToDocument('SYSTEM');
      });
    }
    return undefined;
  }, [isRestoring, isAuthenticated, settingsQuery.data?.theme, theme]);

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
      theme,
      tutorialCompleted,
      onboardingCompleted,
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
      theme,
      tutorialCompleted,
      onboardingCompleted,
      refetch,
      updateSettings,
      updateMutation.isPending,
      formatAmount,
      formatDate,
    ],
  );

  return <SettingsContext.Provider value={value}>{children}</SettingsContext.Provider>;
}
