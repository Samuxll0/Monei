import { useQuery } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { MoneyText } from '../../shared/money/MoneyText';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  type CurrencyCode,
  listAccounts,
} from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import { CURRENCY_OPTIONS } from './settingsApi';
import { useSettings } from './useSettings';

function getSettingsErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? 'No pudimos cargar tu configuración. Intenta de nuevo.';
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

function getSaveErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? 'No pudimos guardar tu moneda principal. Intenta de nuevo.';
  }
  return 'No pudimos guardar el cambio. Revisa tu conexión e intenta de nuevo.';
}

export function SettingsPage() {
  const {
    settings,
    mainCurrency,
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

  useEffect(() => {
    if (settings?.mainCurrency) {
      setSelectedCurrency(settings.mainCurrency);
    }
  }, [settings?.mainCurrency]);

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
  const hasUnsavedChange = settings ? selectedCurrency !== settings.mainCurrency : false;

  const handleSaveCurrency = async () => {
    setFeedbackMessage(null);
    setSaveError(null);
    try {
      const updated = await updateSettings({ mainCurrency: selectedCurrency });
      setFeedbackMessage(
        `Tu moneda principal ahora es ${updated.mainCurrency}. Los montos existentes no se convirtieron.`,
      );
    } catch (err) {
      setSaveError(getSaveErrorMessage(err));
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
              Elige tu moneda principal para mostrar los montos en toda la app.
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
                  className="mt-3 rounded-2xl border border-amber-400/35 bg-amber-400/12 px-4 py-3 text-xs leading-relaxed text-amber-100"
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
                disabled={isUpdating || !hasUnsavedChange}
                className="monei-btn-primary mt-5 min-h-11 w-full px-4 py-3 text-base"
              >
                {isUpdating ? 'Guardando moneda…' : 'Guardar moneda'}
              </button>
            </section>
          </div>
        )}
      </div>
    </main>
  );
}
