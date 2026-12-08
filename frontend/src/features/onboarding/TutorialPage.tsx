import { useState } from 'react';
import { Navigate, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { useSettings } from '../settings/useSettings';

interface TutorialStep {
  id: string;
  badge: string;
  title: string;
  description: string;
  highlight: string;
  toneClass: string;
}

const FIRST_STEP: TutorialStep = {
  id: 'welcome',
  badge: 'Tu dinero en orden',
  title: 'Bienvenido a Monei',
  description:
    'Organiza tus cuentas, anota cada movimiento y sigue tu balance del mes en un solo lugar, sin complicaciones.',
  highlight: 'Todo se actualiza al instante con tus preferencias de moneda, fecha y tema.',
  toneClass: 'monei-card-lime',
};

const TUTORIAL_STEPS: readonly TutorialStep[] = [
  FIRST_STEP,
  {
    id: 'record',
    badge: 'Paso rápido',
    title: 'Registra tus movimientos en segundos',
    description:
      'Usa el botón + en la barra inferior para anotar un gasto, ingreso o transferencia entre tus cuentas.',
    highlight: 'Elige la cuenta, escribe el monto y tus saldos se ajustarán automáticamente.',
    toneClass: 'monei-card-forest',
  },
  {
    id: 'stats',
    badge: 'Resumen claro',
    title: 'Entiende tus finanzas en el inicio',
    description:
      'En Inicio ves cuánto llevas disponible, el balance de tu período y las categorías donde más gastas.',
    highlight: 'Puedes personalizar tu moneda principal y el día en que empieza tu mes desde Configuración.',
    toneClass: 'monei-card-navy',
  },
] as const;

interface TutorialLocationState {
  from?: string;
}

function getSafeReturnPath(state: unknown): string {
  const from = (state as TutorialLocationState | null)?.from;
  if (
    typeof from === 'string' &&
    from.startsWith('/') &&
    !from.startsWith('//') &&
    from !== '/tutorial' &&
    !from.startsWith('/tutorial?') &&
    from !== '/onboarding' &&
    !from.startsWith('/onboarding?')
  ) {
    return from;
  }
  return '/';
}

function getTutorialErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return (
      error.apiError?.message ??
      'No pudimos guardar el progreso del tutorial. Intenta de nuevo.'
    );
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

export function TutorialPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const { settings, isLoading, isError, isFetching, error, refetch, updateSettings, isUpdating } =
    useSettings();

  const [stepIndex, setStepIndex] = useState(0);
  const [saveError, setSaveError] = useState<string | null>(null);

  const isReplay = searchParams.get('modo') === 'repetir';

  if (isLoading && !settings) {
    return (
      <main className="min-h-dvh bg-monei-bg text-monei-text">
        <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6">
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-6">
            <p className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-lime">
              Monei
            </p>
            <p className="text-base font-semibold text-monei-text">
              Preparando tu recorrido inicial…
            </p>
            <div
              aria-hidden="true"
              className="h-2 w-2/3 animate-pulse rounded-full bg-monei-elevated"
            />
          </section>
        </div>
      </main>
    );
  }

  if (isError && !settings) {
    return (
      <main className="min-h-dvh bg-monei-bg text-monei-text">
        <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6">
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-6">
            <div className="space-y-1">
              <h1 className="text-lg font-bold text-monei-text">
                No pudimos cargar el tutorial
              </h1>
              <p className="text-sm text-monei-muted">{getTutorialErrorMessage(error)}</p>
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
        </div>
      </main>
    );
  }

  if (!isReplay && settings?.tutorialCompleted === true) {
    return <Navigate to="/" replace />;
  }

  const totalSteps = TUTORIAL_STEPS.length;
  const currentStep: TutorialStep = TUTORIAL_STEPS[stepIndex] ?? FIRST_STEP;
  const stepNumber = stepIndex + 1;
  const isFirstStep = stepIndex === 0;
  const isLastStep = stepIndex === totalSteps - 1;
  const returnTarget = getSafeReturnPath(location.state);

  const completeAndLeave = async () => {
    if (isReplay) {
      navigate('/configuracion', { replace: true });
      return;
    }

    setSaveError(null);
    try {
      const updated = await updateSettings({ tutorialCompleted: true });
      if (updated.onboardingCompleted === false) {
        navigate('/onboarding', { replace: true, state: { from: returnTarget } });
        return;
      }
      navigate(returnTarget, { replace: true });
    } catch (err) {
      setSaveError(getTutorialErrorMessage(err));
    }
  };

  const handleNext = () => {
    setSaveError(null);
    if (!isLastStep) {
      setStepIndex((prev) => Math.min(prev + 1, totalSteps - 1));
      return;
    }
    void completeAndLeave();
  };

  const handleBack = () => {
    if (isFirstStep || isUpdating) {
      return;
    }
    setSaveError(null);
    setStepIndex((prev) => Math.max(prev - 1, 0));
  };

  const finishLabel = isUpdating
    ? 'Guardando…'
    : isReplay
      ? 'Volver a configuración'
      : 'Empezar';

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-between gap-6 px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="space-y-4">
          <div className="flex items-center justify-between gap-3">
            <span className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-lime">
              Paso {stepNumber} de {totalSteps}
            </span>
            <button
              type="button"
              onClick={() => void completeAndLeave()}
              disabled={isUpdating}
              className="inline-flex min-h-11 items-center rounded-2xl px-3 text-sm font-semibold text-monei-muted transition hover:bg-monei-elevated hover:text-monei-text focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime disabled:opacity-60"
            >
              Saltar
            </button>
          </div>

          <div
            role="progressbar"
            aria-label="Progreso del tutorial inicial"
            aria-valuemin={1}
            aria-valuemax={totalSteps}
            aria-valuenow={stepNumber}
            className="grid grid-cols-3 gap-2"
          >
            {TUTORIAL_STEPS.map((step, index) => {
              const isReached = index <= stepIndex;
              return (
                <span
                  key={step.id}
                  className={`h-2 rounded-full transition-colors ${
                    isReached ? 'bg-monei-lime' : 'bg-monei-elevated'
                  }`}
                />
              );
            })}
          </div>
        </header>

        <section
          aria-live="polite"
          className={`${currentStep.toneClass} flex flex-1 flex-col justify-center gap-4 p-6 sm:p-8`}
        >
          <span
            className={`inline-flex w-fit rounded-full px-3 py-1 text-xs font-semibold ${
              stepIndex === 0
                ? 'bg-black/10 text-[#0b0d0c]'
                : 'border border-monei-border bg-monei-surface/80 text-monei-lime'
            }`}
          >
            {currentStep.badge}
          </span>

          <h1 className="text-2xl font-bold tracking-tight sm:text-3xl">{currentStep.title}</h1>

          <p
            className={`text-base leading-relaxed ${
              stepIndex === 0 ? 'text-[#1b241e]' : 'text-monei-text'
            }`}
          >
            {currentStep.description}
          </p>

          <div
            className={`rounded-2xl p-4 text-sm leading-relaxed ${
              stepIndex === 0
                ? 'border border-black/10 bg-black/5 text-[#0b0d0c]'
                : 'border border-monei-border bg-monei-surface/85 text-monei-muted'
            }`}
          >
            {currentStep.highlight}
          </div>
        </section>

        <footer className="space-y-3">
          {saveError ? (
            <div
              role="alert"
              className="flex flex-col gap-3 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
            >
              <p>{saveError}</p>
              <button
                type="button"
                onClick={() => void completeAndLeave()}
                disabled={isUpdating}
                className="monei-btn-secondary min-h-11 px-4 py-2 text-sm"
              >
                {isUpdating ? 'Guardando…' : 'Reintentar'}
              </button>
            </div>
          ) : null}

          <div className="grid grid-cols-2 gap-3">
            <button
              type="button"
              onClick={handleBack}
              disabled={isFirstStep || isUpdating}
              className="monei-btn-secondary min-h-11 px-4 py-3 text-base"
            >
              Atrás
            </button>
            <button
              type="button"
              onClick={handleNext}
              disabled={isUpdating}
              className="monei-btn-primary min-h-11 px-4 py-3 text-base"
            >
              {isLastStep ? finishLabel : 'Siguiente'}
            </button>
          </div>
        </footer>
      </div>
    </main>
  );
}
