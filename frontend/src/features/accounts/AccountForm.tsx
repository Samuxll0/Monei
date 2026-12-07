import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { formatMoney } from '../../shared/money/formatMoney';
import { useOptionalSettings } from '../settings/useSettings';
import {
  createAccountSchema,
  normalizeInitialBalance,
  updateAccountSchema,
  type CreateAccountFormValues,
} from './accountSchema';
import {
  ACCOUNT_TYPES,
  type AccountType,
  type CreateAccountPayload,
  type UpdateAccountPayload,
} from './accountsApi';

type AccountFormProps =
  | {
      mode?: 'create';
      initialValues?: undefined;
      onSubmitAccount: (payload: CreateAccountPayload) => Promise<void>;
      onCancel?: () => void;
      serverError: string | null;
      isSubmitting: boolean;
    }
  | {
      mode: 'edit';
      initialValues: UpdateAccountPayload;
      onSubmitAccount: (payload: UpdateAccountPayload) => Promise<void>;
      onCancel: () => void;
      serverError: string | null;
      isSubmitting: boolean;
    };

export function AccountTypeIcon({
  type,
  className = 'h-7 w-7',
}: {
  type: AccountType;
  className?: string;
}) {
  switch (type) {
    case 'CASH':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className={className}
        >
          <rect x="2" y="6" width="20" height="12" rx="2" />
          <circle cx="12" cy="12" r="2.5" />
          <path d="M6 12h.01M18 12h.01" />
        </svg>
      );
    case 'BANK':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className={className}
        >
          <path d="M3 10h18" />
          <path d="M5 10v8M9 10v8M15 10v8M19 10v8" />
          <path d="M2 20h20" />
          <path d="M12 3 3 8h18L12 3Z" />
        </svg>
      );
    case 'DIGITAL_WALLET':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className={className}
        >
          <rect x="6" y="2" width="12" height="20" rx="2" />
          <path d="M10 18h4" />
          <path d="M9 8h6M9 12h4" />
        </svg>
      );
    case 'CARD':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className={className}
        >
          <rect x="2" y="5" width="20" height="14" rx="2" />
          <path d="M2 10h20" />
          <path d="M6 15h4" />
        </svg>
      );
  }
}

export function AccountForm(props: AccountFormProps) {
  const { mode = 'create', initialValues, onCancel, serverError, isSubmitting } = props;
  const isEdit = mode === 'edit';
  const settings = useOptionalSettings();
  const mainCurrency = settings?.mainCurrency ?? 'COP';

  const {
    register,
    watch,
    setValue,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<CreateAccountFormValues>({
    resolver: zodResolver(isEdit ? updateAccountSchema : createAccountSchema),
    defaultValues: {
      name: initialValues?.name ?? '',
      type: initialValues?.type ?? 'CASH',
      initialBalance: '',
    },
  });

  const selectedType = watch('type');

  const onValidSubmit = async (values: CreateAccountFormValues) => {
    try {
      if (props.mode === 'edit') {
        await props.onSubmitAccount({
          name: values.name.trim(),
          type: values.type,
        });
      } else {
        await props.onSubmitAccount({
          name: values.name.trim(),
          type: values.type,
          initialBalance: normalizeInitialBalance(values.initialBalance),
        });
        reset({ name: '', type: 'CASH', initialBalance: '' });
      }
    } catch {
      // El estado de error de servidor se gestiona y muestra en serverError.
    }
  };

  return (
    <section
      aria-label={isEdit ? 'Editar cuenta' : 'Crear nueva cuenta'}
      className="monei-card-elevated p-5"
    >
      <div className="mb-4 flex items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-monei-text">
            {isEdit ? 'Editar cuenta' : 'Nueva cuenta'}
          </h2>
          <p className="text-sm text-monei-muted">
            {isEdit
              ? 'Actualiza el nombre o tipo sin modificar el saldo ni los movimientos.'
              : 'Registra dónde tienes tu dinero para empezar a controlarlo.'}
          </p>
        </div>
        {onCancel ? (
          <button
            type="button"
            onClick={onCancel}
            className="inline-flex min-h-11 items-center justify-center rounded-2xl px-3.5 text-sm font-semibold text-monei-muted transition hover:bg-white/5 hover:text-monei-text focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
          >
            Cancelar
          </button>
        ) : null}
      </div>

      {serverError ? (
        <div
          role="alert"
          className="mb-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
        >
          {serverError}
        </div>
      ) : null}

      <form
        noValidate
        aria-busy={isSubmitting}
        onSubmit={handleSubmit(onValidSubmit)}
        className="space-y-5"
      >
        <div className="space-y-1.5">
          <label htmlFor="account-name" className="block text-sm font-medium text-monei-text">
            Nombre de la cuenta
          </label>
          <input
            id="account-name"
            type="text"
            placeholder="Ej. Efectivo, Bancolombia, Nequi"
            className="monei-input px-3.5 py-2.5 text-base"
            aria-invalid={errors.name ? 'true' : 'false'}
            {...register('name')}
          />
          {errors.name ? (
            <p role="alert" className="text-sm text-monei-expense">
              {errors.name.message}
            </p>
          ) : null}
        </div>

        <fieldset className="space-y-2">
          <legend className="block text-sm font-medium text-monei-text">Tipo de cuenta</legend>
          <div className="grid grid-cols-2 gap-3">
            {ACCOUNT_TYPES.map((option) => {
              const isSelected = selectedType === option.value;
              return (
                <button
                  key={option.value}
                  type="button"
                  aria-pressed={isSelected}
                  onClick={() =>
                    setValue('type', option.value, {
                      shouldValidate: true,
                      shouldDirty: true,
                    })
                  }
                  className={`flex min-h-24 flex-col items-center justify-center gap-2 rounded-[20px] border p-3 text-center transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                    isSelected
                      ? 'border-monei-lime bg-monei-lime/12 text-monei-text ring-1 ring-monei-lime/35'
                      : 'border-monei-border bg-monei-surface text-monei-text hover:border-monei-border-strong hover:bg-monei-elevated'
                  }`}
                >
                  <AccountTypeIcon
                    type={option.value}
                    className={`h-8 w-8 ${isSelected ? 'text-monei-lime' : 'text-monei-muted'}`}
                  />
                  <span className="text-sm font-semibold leading-tight">{option.label}</span>
                  <span
                    className={`text-xs leading-tight ${
                      isSelected ? 'text-monei-text/80' : 'text-monei-muted'
                    }`}
                  >
                    {option.description}
                  </span>
                </button>
              );
            })}
          </div>
          {errors.type ? (
            <p role="alert" className="text-sm text-monei-expense">
              {errors.type.message}
            </p>
          ) : null}
        </fieldset>

        {!isEdit ? (
          <div className="space-y-1.5">
            <label
              htmlFor="account-initial-balance"
              className="block text-sm font-medium text-monei-text"
            >
              Saldo inicial ({mainCurrency})
            </label>
            <input
              id="account-initial-balance"
              type="text"
              inputMode="decimal"
              placeholder="0.00"
              className="monei-input tabular-nums px-3.5 py-2.5 text-base"
              aria-invalid={errors.initialBalance ? 'true' : 'false'}
              {...register('initialBalance')}
            />
            <p className="text-xs text-monei-muted">
              Si lo dejas vacío, iniciará en {formatMoney(0, mainCurrency)}. Solo las tarjetas admiten saldo negativo.
            </p>
            {errors.initialBalance ? (
              <p role="alert" className="text-sm text-monei-expense">
                {errors.initialBalance.message}
              </p>
            ) : null}
          </div>
        ) : null}

        <button
          type="submit"
          disabled={isSubmitting}
          className="monei-btn-primary w-full px-4 py-3 text-base"
        >
          {isSubmitting ? 'Guardando…' : isEdit ? 'Guardar cambios' : 'Guardar cuenta'}
        </button>
      </form>
    </section>
  );
}
