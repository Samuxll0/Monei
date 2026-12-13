import { useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import {
  formatIsoDate,
  formatPeriodRangeShort,
  getCurrentFinancialBogotaMonth,
  getPeriodForMonth,
} from '../../shared/date/formatDate';
import { formatMoney } from '../../shared/money/formatMoney';
import { MoneyText } from '../../shared/money/MoneyText';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  type CurrencyCode,
  listAccounts,
} from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import {
  CURRENCY_OPTIONS,
  DATE_FORMAT_OPTIONS,
  type DateFormatOption,
  MONTH_START_DAYS,
  THEME_OPTIONS,
  type ThemeOption,
} from './settingsApi';
import { applyThemeToDocument } from '../../shared/theme/theme';
import { useSettings } from './useSettings';

function getSettingsErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? 'No pudimos cargar tu configuración. Intenta de nuevo.';
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

function getSaveErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? fallback;
  }
  return 'No pudimos guardar el cambio. Revisa tu conexión e intenta de nuevo.';
}

export function SettingsPage() {
  const {
    settings,
    mainCurrency,
    dateFormat,
    monthStartDay,
    theme,
    isLoading,
    isError,
    isFetching,
    error,
    refetch,
    updateSettings,
    isUpdating,
  } = useSettings();

  const [selectedCurrency, setSelectedCurrency] = useState<CurrencyCode>(mainCurrency);
  const [feedbackMessage, setFeedbackMessage] = useState<string | null>(null);
  const [saveError, setSaveError] = useState<string | null>(null);

  const [selectedDateFormat, setSelectedDateFormat] = useState<DateFormatOption>(dateFormat);
  const [dateFeedback, setDateFeedback] = useState<string | null>(null);
  const [dateSaveError, setDateSaveError] = useState<string | null>(null);

  const [selectedMonthStartDay, setSelectedMonthStartDay] = useState<number>(monthStartDay);
  const [monthStartFeedback, setMonthStartFeedback] = useState<string | null>(null);
  const [monthStartSaveError, setMonthStartSaveError] = useState<string | null>(null);

  const [selectedTheme, setSelectedTheme] = useState<ThemeOption>(theme);
  const [themeFeedback, setThemeFeedback] = useState<string | null>(null);
  const [themeSaveError, setThemeSaveError] = useState<string | null>(null);

  useEffect(() => {
    if (settings?.mainCurrency) {
      setSelectedCurrency(settings.mainCurrency);
    }
  }, [settings?.mainCurrency]);

  useEffect(() => {
    if (settings?.dateFormat) {
      setSelectedDateFormat(settings.dateFormat);
    }
  }, [settings?.dateFormat]);

  useEffect(() => {
    if (typeof settings?.monthStartDay === 'number') {
      setSelectedMonthStartDay(settings.monthStartDay);
    }
  }, [settings?.monthStartDay]);

  useEffect(() => {
    if (settings?.theme) {
      setSelectedTheme(settings.theme);
    }
  }, [settings?.theme]);

  useEffect(() => {
    return () => {
      applyThemeToDocument(theme);
    };
  }, [theme]);

  const accountsQuery = useQuery({
    queryKey: ACCOUNTS_ARCHIVED_QUERY_KEY,
    queryFn: () => listAccounts(true),
    enabled: Boolean(settings),
  });

  const accounts = accountsQuery.data?.accounts ?? [];
  const otherCurrencyAccounts = accounts.filter(
    (account) => account.currency !== selectedCurrency,
  );
  const hasOtherCurrencyAccounts = otherCurrencyAccounts.length > 0;
  const hasAccounts = accountsQuery.isSuccess && accounts.length === 0;
  const hasUnsavedCurrency = settings ? selectedCurrency !== settings.mainCurrency : false;
  const hasUnsavedDateFormat = settings ? selectedDateFormat !== settings.dateFormat : false;
  const hasUnsavedMonthStartDay = settings ? selectedMonthStartDay !== settings.monthStartDay : false;
  const hasUnsavedTheme = settings ? selectedTheme !== settings.theme : false;

  const previewPeriodMonth = getCurrentFinancialBogotaMonth(selectedMonthStartDay);
  const previewPeriod = getPeriodForMonth(previewPeriodMonth, selectedMonthStartDay);
  const previewPeriodRange = formatPeriodRangeShort(
    previewPeriod.periodStart,
    previewPeriod.periodEnd,
  );

  const handleSaveCurrency = async () => {
    setFeedbackMessage(null);
    setSaveError(null);
    try {
      const updated = await updateSettings({ mainCurrency: selectedCurrency });
      setFeedbackMessage(
        `Tu moneda principal ahora es ${updated.mainCurrency}. Los montos existentes no se convirtieron.`,
      );
    } catch (err) {
      setSaveError(getSaveErrorMessage(err, 'No pudimos guardar tu moneda principal. Intenta de nuevo.'));
    }
  };

  const handleSaveDateFormat = async () => {
    setDateFeedback(null);
    setDateSaveError(null);
    try {
      const updated = await updateSettings({ dateFormat: selectedDateFormat });
      setDateFeedback(
        `Tu formato de fecha ahora es ${updated.dateFormat}.`,
      );
    } catch (err) {
      setDateSaveError(getSaveErrorMessage(err, 'No pudimos guardar tu formato de fecha. Intenta de nuevo.'));
    }
  };

  const handleSaveMonthStartDay = async () => {
    setMonthStartFeedback(null);
    setMonthStartSaveError(null);
    try {
      const updated = await updateSettings({ monthStartDay: selectedMonthStartDay });
      setMonthStartFeedback(
        `Tu mes financiero ahora empieza el día ${updated.monthStartDay}.`,
      );
    } catch (err) {
      setMonthStartSaveError(
        getSaveErrorMessage(err, 'No pudimos guardar el día de inicio del mes. Intenta de nuevo.'),
      );
    }
  };

  const handleSaveTheme = async () => {
    setThemeFeedback(null);
    setThemeSaveError(null);
    try {
      const updated = await updateSettings({ theme: selectedTheme });
      const label =
        THEME_OPTIONS.find((option) => option.value === updated.theme)?.label ?? updated.theme;
      setThemeFeedback(`Tu tema visual ahora es ${label}.`);
    } catch (err) {
      setThemeSaveError(
        getSaveErrorMessage(err, 'No pudimos guardar tu tema visual. Intenta de nuevo.'),
      );
    }
  };

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pt-6 pb-28 sm:max-w-lg sm:pt-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="min-w-0 space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ← Volver al inicio
            </Link>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">Configuración</h1>
            <p className="text-sm text-monei-muted">
              Personaliza tu moneda principal, formato de fechas, inicio del mes y tema visual.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {isLoading && !settings ? (
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-5">
            <div className="flex items-center gap-2.5">
              <span
                aria-hidden="true"
                className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
              />
              <p className="text-base font-semibold text-monei-text">
                Cargando tu configuración…
              </p>
            </div>
            <div
              aria-hidden="true"
              className="h-2 w-2/3 animate-pulse rounded-full bg-monei-elevated"
            />
          </section>
        ) : isError && !settings ? (
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
            <div className="space-y-1">
              <p className="text-base font-semibold text-monei-text">
                No pudimos cargar tu configuración
              </p>
              <p className="text-sm text-monei-muted">{getSettingsErrorMessage(error)}</p>
            </div>
            <button
              type="button"
              onClick={() => void refetch()}
              disabled={isFetching}
              className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
            >
              {isFetching ? 'Reintentando…' : 'Reintentar'}
            </button>
          </section>
        ) : (
          <div className="space-y-5">
            <section className="monei-card p-5">
              <div className="space-y-1">
                <h2 className="text-lg font-semibold text-monei-text">Moneda principal</h2>
                <p className="text-sm text-monei-muted">
                  Define el formato de dinero en resúmenes, listados y nuevas cuentas.
                </p>
              </div>

              {feedbackMessage ? (
                <div
                  role="status"
                  className="mt-4 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
                >
                  {feedbackMessage}
                </div>
              ) : null}

              {saveError ? (
                <div
                  role="alert"
                  className="mt-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {saveError}
                </div>
              ) : null}

              <div
                role="radiogroup"
                aria-label="Moneda principal"
                className="mt-4 space-y-2.5"
              >
                {CURRENCY_OPTIONS.map((option) => {
                  const isSelected = selectedCurrency === option.code;
                  return (
                    <button
                      key={option.code}
                      type="button"
                      role="radio"
                      aria-checked={isSelected}
                      disabled={isUpdating}
                      onClick={() => {
                        setSelectedCurrency(option.code);
                        setFeedbackMessage(null);
                        setSaveError(null);
                      }}
                      className={`flex min-h-14 w-full items-center justify-between gap-3 rounded-2xl border px-4 py-3 text-left transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                        isSelected
                          ? 'border-monei-lime bg-monei-lime/12 text-monei-text ring-1 ring-monei-lime/35'
                          : 'border-monei-border bg-monei-surface text-monei-text hover:border-monei-border-strong hover:bg-monei-elevated'
                      }`}
                    >
                      <div className="min-w-0 space-y-0.5">
                        <p className="text-sm font-semibold text-monei-text">{option.label}</p>
                        <p className="text-xs text-monei-muted">{option.description}</p>
                      </div>
                      <span className="shrink-0 rounded-xl border border-white/10 bg-monei-elevated px-2.5 py-1 text-xs font-bold tabular-nums text-monei-lime">
                        {formatMoney(1250000.5, option.code)}
                      </span>
                    </button>
                  );
                })}
              </div>

              <div className="mt-4 rounded-2xl border border-monei-border bg-monei-elevated/60 p-4">
                <p className="text-xs font-semibold uppercase tracking-[0.12em] text-monei-muted">
                  Vista previa en {selectedCurrency}
                </p>
                <div className="mt-2 flex flex-wrap items-baseline justify-between gap-2">
                  <span className="text-sm text-monei-muted">Ejemplo de saldo</span>
                  <MoneyText
                    amount={1250000.5}
                    currency={selectedCurrency}
                    type="BALANCE"
                    className="text-xl font-bold text-monei-text"
                  />
                </div>
              </div>

              <div
                role="note"
                className="mt-4 rounded-2xl border border-white/10 bg-monei-surface px-4 py-3 text-xs leading-relaxed text-monei-muted"
              >
                Cambiar tu moneda principal solo actualiza el formato visual en la app y la moneda
                de las cuentas nuevas. <strong className="text-monei-text">No convierte</strong>{' '}
                automáticamente los saldos ni movimientos ya registrados.
              </div>

              {hasOtherCurrencyAccounts ? (
                <div
                  role="alert"
                  className="mt-3 rounded-2xl border border-amber-600/35 bg-amber-500/12 px-4 py-3 text-xs leading-relaxed text-amber-950 dark:border-amber-400/35 dark:bg-amber-400/12 dark:text-amber-100"
                >
                  Tienes {otherCurrencyAccounts.length}{' '}
                  {otherCurrencyAccounts.length === 1 ? 'cuenta' : 'cuentas'} en otra moneda. Sus
                  saldos existentes no se convertirán automáticamente al guardar este cambio.
                </div>
              ) : hasAccounts ? (
                <p className="mt-3 text-xs text-monei-muted">
                  Aún no tienes cuentas creadas. Tu primera cuenta usará{' '}
                  <span className="font-semibold text-monei-text">{selectedCurrency}</span> de forma
                  predeterminada.
                </p>
              ) : null}

              <button
                type="button"
                onClick={() => void handleSaveCurrency()}
                disabled={isUpdating || !hasUnsavedCurrency}
                className="monei-btn-primary mt-5 min-h-11 w-full px-4 py-3 text-base"
              >
                {isUpdating ? 'Guardando moneda…' : 'Guardar moneda'}
              </button>
            </section>

            <section className="monei-card p-5">
              <div className="space-y-1">
                <h2 className="text-lg font-semibold text-monei-text">Formato de fecha</h2>
                <p className="text-sm text-monei-muted">
                  Elige cómo se muestran las fechas en movimientos, filtros y reportes.
                </p>
              </div>

              {dateFeedback ? (
                <div
                  role="status"
                  className="mt-4 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
                >
                  {dateFeedback}
                </div>
              ) : null}

              {dateSaveError ? (
                <div
                  role="alert"
                  className="mt-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {dateSaveError}
                </div>
              ) : null}

              <div
                role="radiogroup"
                aria-label="Formato de fecha"
                className="mt-4 space-y-2.5"
              >
                {DATE_FORMAT_OPTIONS.map((option) => {
                  const isSelected = selectedDateFormat === option.value;
                  return (
                    <button
                      key={option.value}
                      type="button"
                      role="radio"
                      aria-checked={isSelected}
                      disabled={isUpdating}
                      onClick={() => {
                        setSelectedDateFormat(option.value);
                        setDateFeedback(null);
                        setDateSaveError(null);
                      }}
                      className={`flex min-h-14 w-full items-center justify-between gap-3 rounded-2xl border px-4 py-3 text-left transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                        isSelected
                          ? 'border-monei-lime bg-monei-lime/12 text-monei-text ring-1 ring-monei-lime/35'
                          : 'border-monei-border bg-monei-surface text-monei-text hover:border-monei-border-strong hover:bg-monei-elevated'
                      }`}
                    >
                      <div className="min-w-0 space-y-0.5">
                        <p className="text-sm font-semibold text-monei-text">{option.label}</p>
                        <p className="text-xs text-monei-muted">{option.description}</p>
                      </div>
                      <span className="shrink-0 rounded-xl border border-white/10 bg-monei-elevated px-2.5 py-1 text-xs font-bold tabular-nums text-monei-lime">
                        {formatIsoDate('2026-12-15', option.value)}
                      </span>
                    </button>
                  );
                })}
              </div>

              <button
                type="button"
                onClick={() => void handleSaveDateFormat()}
                disabled={isUpdating || !hasUnsavedDateFormat}
                className="monei-btn-primary mt-5 min-h-11 w-full px-4 py-3 text-base"
              >
                {isUpdating ? 'Guardando formato…' : 'Guardar formato de fecha'}
              </button>
            </section>

            <section className="monei-card p-5">
              <div className="space-y-1">
                <h2 className="text-lg font-semibold text-monei-text">Día de inicio del mes</h2>
                <p className="text-sm text-monei-muted">
                  Alinea tus reportes con tu ciclo de pago eligiendo un día entre 1 y 28.
                </p>
              </div>

              {monthStartFeedback ? (
                <div
                  role="status"
                  className="mt-4 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
                >
                  {monthStartFeedback}
                </div>
              ) : null}

              {monthStartSaveError ? (
                <div
                  role="alert"
                  className="mt-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {monthStartSaveError}
                </div>
              ) : null}

              <div className="mt-4 space-y-1.5">
                <label
                  htmlFor="month-start-day"
                  className="block text-sm font-medium text-monei-text"
                >
                  Día del mes en que empieza tu período
                </label>
                <select
                  id="month-start-day"
                  value={selectedMonthStartDay}
                  disabled={isUpdating}
                  onChange={(event) => {
                    setSelectedMonthStartDay(Number(event.target.value));
                    setMonthStartFeedback(null);
                    setMonthStartSaveError(null);
                  }}
                  className="monei-input min-h-11 px-3.5 py-2.5 text-base"
                >
                  {MONTH_START_DAYS.map((day) => (
                    <option key={day} value={day}>
                      Día {day}
                    </option>
                  ))}
                </select>
              </div>

              <div className="mt-4 rounded-2xl border border-monei-border bg-monei-elevated/60 p-4">
                <p className="text-xs font-semibold uppercase tracking-[0.12em] text-monei-muted">
                  Período actual con día {selectedMonthStartDay}
                </p>
                <p className="mt-1.5 text-base font-bold text-monei-lime">
                  {previewPeriodRange}
                </p>
                <p className="mt-1 text-xs text-monei-muted">
                  Cambiar este día no modifica tus movimientos; solo define cómo se agrupan en los
                  reportes.
                </p>
              </div>

              <button
                type="button"
                onClick={() => void handleSaveMonthStartDay()}
                disabled={isUpdating || !hasUnsavedMonthStartDay}
                className="monei-btn-primary mt-5 min-h-11 w-full px-4 py-3 text-base"
              >
                {isUpdating ? 'Guardando día…' : 'Guardar día de inicio'}
              </button>
            </section>

            <section className="monei-card p-5">
              <div className="space-y-1">
                <h2 className="text-lg font-semibold text-monei-text">Tema visual</h2>
                <p className="text-sm text-monei-muted">
                  Cambia entre claro, oscuro o automático según la preferencia de tu dispositivo.
                </p>
              </div>

              {themeFeedback ? (
                <div
                  role="status"
                  className="mt-4 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
                >
                  {themeFeedback}
                </div>
              ) : null}

              {themeSaveError ? (
                <div
                  role="alert"
                  className="mt-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {themeSaveError}
                </div>
              ) : null}

              <div role="radiogroup" aria-label="Tema visual" className="mt-4 space-y-2.5">
                {THEME_OPTIONS.map((option) => {
                  const isSelected = selectedTheme === option.value;
                  return (
                    <button
                      key={option.value}
                      type="button"
                      role="radio"
                      aria-checked={isSelected}
                      disabled={isUpdating}
                      onClick={() => {
                        setSelectedTheme(option.value);
                        setThemeFeedback(null);
                        setThemeSaveError(null);
                        applyThemeToDocument(option.value);
                      }}
                      className={`flex min-h-14 w-full items-center justify-between gap-3 rounded-2xl border px-4 py-3 text-left transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                        isSelected
                          ? 'border-monei-lime bg-monei-lime/12 text-monei-text ring-1 ring-monei-lime/35'
                          : 'border-monei-border bg-monei-surface text-monei-text hover:border-monei-border-strong hover:bg-monei-elevated'
                      }`}
                    >
                      <div className="min-w-0 space-y-0.5">
                        <p className="text-sm font-semibold text-monei-text">{option.label}</p>
                        <p className="text-xs text-monei-muted">{option.description}</p>
                      </div>
                      <span
                        aria-hidden="true"
                        className={`h-5 w-5 shrink-0 rounded-full border-2 ${
                          isSelected
                            ? 'border-monei-lime bg-monei-lime'
                            : 'border-monei-border-strong bg-monei-elevated'
                        }`}
                      />
                    </button>
                  );
                })}
              </div>

              <div className="mt-4 rounded-2xl border border-monei-border bg-monei-elevated/60 p-4">
                <p className="text-xs font-semibold uppercase tracking-[0.12em] text-monei-muted">
                  Contraste de ingresos y gastos
                </p>
                <div className="mt-2 flex flex-wrap items-center justify-between gap-3">
                  <MoneyText
                    amount={150000}
                    currency={mainCurrency}
                    type="INCOME"
                    className="text-sm font-bold"
                  />
                  <MoneyText
                    amount={45000}
                    currency={mainCurrency}
                    type="EXPENSE"
                    className="text-sm font-bold"
                  />
                </div>
              </div>

              <button
                type="button"
                onClick={() => void handleSaveTheme()}
                disabled={isUpdating || !hasUnsavedTheme}
                className="monei-btn-primary mt-5 min-h-11 w-full px-4 py-3 text-base"
              >
                {isUpdating ? 'Guardando tema…' : 'Guardar tema'}
              </button>
            </section>

            <section className="monei-card p-5">
              <div className="space-y-1">
                <h2 className="text-lg font-semibold text-monei-text">WhatsApp</h2>
                <p className="text-sm text-monei-muted">
                  Vincula tu número de WhatsApp para registrar gastos e ingresos con un mensaje.
                </p>
              </div>
              <Link
                to="/configuracion/whatsapp"
                className="monei-btn-secondary mt-4 min-h-11 w-full px-4 py-3 text-base"
              >
                Vincular WhatsApp
              </Link>
            </section>

            <section className="monei-card p-5">
              <div className="space-y-1">
                <h2 className="text-lg font-semibold text-monei-text">Ayuda y tutorial</h2>
                <p className="text-sm text-monei-muted">
                  Repasa cuando quieras los tres pasos básicos para registrar movimientos y revisar
                  tu inicio.
                </p>
              </div>
              <Link
                to="/tutorial?modo=repetir"
                className="monei-btn-secondary mt-4 min-h-11 w-full px-4 py-3 text-base"
              >
                Ver tutorial de nuevo
              </Link>
            </section>
          </div>
        )}
      </div>
    </main>
  );
}
