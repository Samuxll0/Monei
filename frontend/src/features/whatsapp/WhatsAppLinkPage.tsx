import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { ProfileMenu } from '../auth/ProfileMenu';
import { useSettings } from '../settings/useSettings';
import {
  generateWhatsAppLinkCode,
  getWhatsAppLinkStatus,
  unlinkWhatsApp,
  WHATSAPP_LINK_QUERY_KEY,
  type WhatsAppLinkCode,
  type WhatsAppLinkStatus,
} from './whatsappApi';

function getRequestErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? fallback;
  }
  return fallback;
}

function computeRemainingSeconds(expiresAtIso: string | null, nowMs: number): number {
  if (!expiresAtIso) {
    return 0;
  }
  const expiresMs = Date.parse(expiresAtIso);
  if (Number.isNaN(expiresMs)) {
    return 0;
  }
  return Math.max(0, Math.ceil((expiresMs - nowMs) / 1000));
}

function formatCountdown(totalSeconds: number): string {
  const safe = Math.max(0, totalSeconds);
  const minutes = Math.floor(safe / 60);
  const seconds = safe % 60;
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`;
}

export function WhatsAppLinkPage() {
  const queryClient = useQueryClient();
  const { formatDate } = useSettings();

  const [generatedCode, setGeneratedCode] = useState<WhatsAppLinkCode | null>(null);
  const [nowMs, setNowMs] = useState<number>(() => Date.now());
  const [copiedFeedback, setCopiedFeedback] = useState<string | null>(null);
  const [actionFeedback, setActionFeedback] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [confirmUnlinkOpen, setConfirmUnlinkOpen] = useState(false);

  const statusQuery = useQuery<WhatsAppLinkStatus>({
    queryKey: WHATSAPP_LINK_QUERY_KEY,
    queryFn: getWhatsAppLinkStatus,
    refetchInterval: (query) => {
      const current = query.state.data;
      if (current?.linked) {
        return false;
      }
      if (generatedCode || current?.status === 'PENDING') {
        return 4000;
      }
      return false;
    },
  });

  const activeExpiresAt =
    generatedCode?.expiresAt ?? statusQuery.data?.pendingCodeExpiresAt ?? null;
  const remainingSeconds = computeRemainingSeconds(activeExpiresAt, nowMs);
  const hasActiveCountdown = Boolean(activeExpiresAt && remainingSeconds > 0);

  useEffect(() => {
    if (!activeExpiresAt || statusQuery.data?.linked) {
      return undefined;
    }
    setNowMs(Date.now());
    const intervalId = window.setInterval(() => {
      setNowMs(Date.now());
    }, 1000);
    return () => {
      window.clearInterval(intervalId);
    };
  }, [activeExpiresAt, statusQuery.data?.linked]);

  useEffect(() => {
    if (statusQuery.data?.linked) {
      setGeneratedCode(null);
      setCopiedFeedback(null);
      setActionError(null);
    }
  }, [statusQuery.data?.linked]);

  const generateMutation = useMutation({
    mutationFn: generateWhatsAppLinkCode,
    onSuccess: async (response) => {
      setGeneratedCode(response);
      setNowMs(Date.now());
      setCopiedFeedback(null);
      setActionFeedback(null);
      setActionError(null);
      await queryClient.invalidateQueries({ queryKey: WHATSAPP_LINK_QUERY_KEY });
    },
    onError: async (error) => {
      setActionError(
        getRequestErrorMessage(
          error,
          'No pudimos generar el código de vinculación. Intenta de nuevo.',
        ),
      );
      await queryClient.invalidateQueries({ queryKey: WHATSAPP_LINK_QUERY_KEY });
    },
  });

  const unlinkMutation = useMutation({
    mutationFn: unlinkWhatsApp,
    onSuccess: async () => {
      setConfirmUnlinkOpen(false);
      setGeneratedCode(null);
      setCopiedFeedback(null);
      setActionError(null);
      setActionFeedback('Tu número de WhatsApp quedó desvinculado.');
      await queryClient.invalidateQueries({ queryKey: WHATSAPP_LINK_QUERY_KEY });
    },
    onError: (error) => {
      setActionError(
        getRequestErrorMessage(
          error,
          'No pudimos desvincular tu número de WhatsApp. Intenta de nuevo.',
        ),
      );
    },
  });

  const handleCopyCode = async () => {
    if (!generatedCode) {
      return;
    }
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(generatedCode.code);
        setCopiedFeedback('Código copiado.');
      }
    } catch {
      setCopiedFeedback('Copia el código manualmente desde la pantalla.');
    }
  };

  const linkStatus = statusQuery.data;
  const botPhone = generatedCode?.botPhoneNumber ?? linkStatus?.botPhoneNumber ?? null;
  const isCodeExpired = Boolean(generatedCode && remainingSeconds <= 0);

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pt-6 pb-28 sm:max-w-lg sm:pt-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="min-w-0 space-y-1">
            <Link
              to="/configuracion"
              className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ← Volver a configuración
            </Link>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">
              Vincular WhatsApp
            </h1>
            <p className="text-sm text-monei-muted">
              Conecta un único número de WhatsApp a tu cuenta para registrar movimientos por chat.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {statusQuery.isLoading && !linkStatus ? (
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-5">
            <div className="flex items-center gap-2.5">
              <span
                aria-hidden="true"
                className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
              />
              <p className="text-base font-semibold text-monei-text">
                Cargando estado de WhatsApp…
              </p>
            </div>
            <div
              aria-hidden="true"
              className="h-2 w-2/3 animate-pulse rounded-full bg-monei-elevated"
            />
          </section>
        ) : statusQuery.isError && !linkStatus ? (
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
            <div className="space-y-1">
              <p className="text-base font-semibold text-monei-text">
                No pudimos consultar tu vinculación de WhatsApp
              </p>
              <p className="text-sm text-monei-muted">
                {getRequestErrorMessage(
                  statusQuery.error,
                  'Ocurrió un problema al cargar el estado de WhatsApp. Intenta de nuevo.',
                )}
              </p>
            </div>
            <button
              type="button"
              onClick={() => void statusQuery.refetch()}
              className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
            >
              Reintentar
            </button>
          </section>
        ) : linkStatus?.linked ? (
          <section className="monei-card space-y-4 p-5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-lg font-semibold text-monei-text">Estado de conexión</h2>
              <span className="inline-flex items-center rounded-full border border-monei-income/35 bg-monei-income/12 px-3 py-1 text-xs font-semibold text-monei-income">
                Número vinculado
              </span>
            </div>

            <div className="rounded-2xl border border-monei-border bg-monei-elevated/60 p-4 space-y-1">
              <p className="text-xs font-semibold uppercase tracking-[0.12em] text-monei-muted">
                Número conectado
              </p>
              <p className="text-lg font-bold tracking-wide text-monei-text tabular-nums">
                {linkStatus.maskedPhone ?? '***'}
              </p>
              {linkStatus.linkedAt ? (
                <p className="text-xs text-monei-muted">
                  Vinculado el {formatDate(linkStatus.linkedAt.slice(0, 10))}
                </p>
              ) : null}
            </div>

            <p className="text-xs text-monei-muted">
              Si desvinculas tu número, dejarás de registrar gastos desde WhatsApp, pero tus
              movimientos ya guardados se conservarán intactos.
            </p>

            {actionError ? (
              <p
                role="alert"
                className="rounded-xl border border-monei-expense/35 bg-monei-expense/10 px-3 py-2 text-xs text-monei-expense"
              >
                {actionError}
              </p>
            ) : null}

            {!confirmUnlinkOpen ? (
              <button
                type="button"
                onClick={() => {
                  setActionFeedback(null);
                  setActionError(null);
                  setConfirmUnlinkOpen(true);
                }}
                className="inline-flex min-h-11 w-full items-center justify-center rounded-xl border border-monei-expense/45 bg-monei-expense/10 px-4 py-3 text-base font-semibold text-monei-expense transition hover:bg-monei-expense/18 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
              >
                Desvincular WhatsApp
              </button>
            ) : (
              <div
                role="dialog"
                aria-label="Confirmar desvinculación de WhatsApp"
                className="space-y-3 rounded-2xl border border-monei-expense/35 bg-monei-elevated p-4"
              >
                <p className="text-sm font-semibold text-monei-text">
                  ¿Desvincular {linkStatus.maskedPhone ?? 'tu número'}?
                </p>
                <p className="text-xs text-monei-muted">
                  Podrás volver a vincular un número generando un código nuevo cuando quieras.
                </p>
                <div className="flex flex-col gap-2 sm:flex-row">
                  <button
                    type="button"
                    disabled={unlinkMutation.isPending}
                    onClick={() => unlinkMutation.mutate()}
                    className="inline-flex min-h-11 flex-1 items-center justify-center rounded-xl bg-monei-expense px-4 py-2.5 text-sm font-semibold text-white transition hover:opacity-90 disabled:opacity-60"
                  >
                    {unlinkMutation.isPending ? 'Desvinculando…' : 'Sí, desvincular'}
                  </button>
                  <button
                    type="button"
                    disabled={unlinkMutation.isPending}
                    onClick={() => setConfirmUnlinkOpen(false)}
                    className="monei-btn-secondary min-h-11 flex-1 px-4 py-2.5 text-sm"
                  >
                    Cancelar
                  </button>
                </div>
              </div>
            )}
          </section>
        ) : (
          <section className="monei-card space-y-4 p-5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h2 className="text-lg font-semibold text-monei-text">Conecta tu número</h2>
              <span className="inline-flex items-center rounded-full border border-monei-border-strong bg-monei-elevated px-3 py-1 text-xs font-semibold text-monei-muted">
                Sin vincular
              </span>
            </div>

            {actionFeedback ? (
              <p
                role="status"
                aria-live="polite"
                className="rounded-xl border border-monei-income/35 bg-monei-income/12 px-3 py-2 text-xs font-medium text-monei-income"
              >
                {actionFeedback}
              </p>
            ) : null}

            {actionError ? (
              <p
                role="alert"
                className="rounded-xl border border-monei-expense/35 bg-monei-expense/10 px-3 py-2 text-xs text-monei-expense"
              >
                {actionError}
              </p>
            ) : null}

            {generatedCode && !isCodeExpired ? (
              <div className="space-y-4">
                <div className="rounded-2xl border border-monei-lime/40 bg-monei-lime/10 p-4 text-center space-y-2">
                  <p className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-muted">
                    Tu código temporal
                  </p>
                  <p
                    data-testid="whatsapp-link-code"
                    className="font-mono text-3xl font-bold tracking-[0.28em] text-monei-text tabular-nums"
                  >
                    {generatedCode.code}
                  </p>
                  <p
                    role="timer"
                    aria-live="off"
                    className="text-xs font-semibold text-monei-lime tabular-nums"
                  >
                    Expira en {formatCountdown(remainingSeconds)}
                  </p>
                </div>

                <ol className="space-y-2 rounded-2xl border border-monei-border bg-monei-elevated/60 p-4 text-sm text-monei-text">
                  <li>
                    1. Abre WhatsApp en el número que quieres vincular.
                  </li>
                  <li>
                    2. Envía el código de 6 dígitos{' '}
                    {botPhone ? (
                      <>
                        al número oficial <strong className="tabular-nums">{botPhone}</strong>.
                      </>
                    ) : (
                      'al número oficial de Monei.'
                    )}
                  </li>
                  <li>
                    3. Espera la confirmación «Listo, tu número quedó vinculado» en tu chat.
                  </li>
                </ol>

                {copiedFeedback ? (
                  <p role="status" className="text-xs font-medium text-monei-income">
                    {copiedFeedback}
                  </p>
                ) : null}

                <div className="flex flex-col gap-2.5">
                  <button
                    type="button"
                    onClick={() => void handleCopyCode()}
                    className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
                  >
                    Copiar código
                  </button>
                  <button
                    type="button"
                    disabled={statusQuery.isFetching}
                    onClick={() => void statusQuery.refetch()}
                    className="monei-btn-secondary min-h-11 w-full px-4 py-3 text-sm"
                  >
                    {statusQuery.isFetching ? 'Verificando…' : 'Ya envié el código, verificar'}
                  </button>
                  <button
                    type="button"
                    disabled={generateMutation.isPending}
                    onClick={() => generateMutation.mutate()}
                    className="monei-btn-secondary min-h-11 w-full px-4 py-3 text-sm"
                  >
                    {generateMutation.isPending ? 'Generando…' : 'Generar nuevo código'}
                  </button>
                </div>
              </div>
            ) : (
              <div className="space-y-4">
                {isCodeExpired ? (
                  <p
                    role="status"
                    className="rounded-xl border border-monei-border-strong bg-monei-elevated px-3 py-2.5 text-xs text-monei-text"
                  >
                    El código anterior venció. Genera un nuevo código de 6 dígitos para continuar.
                  </p>
                ) : linkStatus?.status === 'PENDING' && hasActiveCountdown ? (
                  <p className="rounded-xl border border-monei-border bg-monei-elevated/60 px-3 py-2.5 text-xs text-monei-muted">
                    Ya generaste un código que vence en{' '}
                    <strong className="text-monei-text tabular-nums">
                      {formatCountdown(remainingSeconds)}
                    </strong>
                    . Si ya lo enviaste o prefieres uno nuevo, genera otro código abajo.
                  </p>
                ) : (
                  <p className="text-sm text-monei-muted">
                    Genera un código único válido por 10 minutos y envíalo por WhatsApp{' '}
                    {botPhone ? `al ${botPhone}` : 'al número oficial de Monei'}.
                  </p>
                )}

                <button
                  type="button"
                  disabled={generateMutation.isPending}
                  onClick={() => generateMutation.mutate()}
                  className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
                >
                  {generateMutation.isPending
                    ? 'Generando código…'
                    : 'Generar código de vinculación'}
                </button>
              </div>
            )}
          </section>
        )}
      </div>
    </main>
  );
}
