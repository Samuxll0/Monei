import { Link } from 'react-router-dom';

export type EmptyStateIcon = 'transactions' | 'search' | 'accounts' | 'categories' | 'stats';

export interface EmptyStateAction {
  label: string;
  to?: string;
  onClick?: () => void;
}

export interface EmptyStateProps {
  icon: EmptyStateIcon;
  title: string;
  description: string;
  action?: EmptyStateAction;
  compact?: boolean;
  className?: string;
}

function EmptyStateGraphic({ icon }: { icon: EmptyStateIcon }) {
  switch (icon) {
    case 'transactions':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-6 w-6"
        >
          <path d="M8 6h13" />
          <path d="M8 12h13" />
          <path d="M8 18h13" />
          <path d="M3 6h.01" />
          <path d="M3 12h.01" />
          <path d="M3 18h.01" />
        </svg>
      );
    case 'search':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-6 w-6"
        >
          <circle cx="11" cy="11" r="8" />
          <path d="m21 21-4.3-4.3" />
        </svg>
      );
    case 'accounts':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-6 w-6"
        >
          <path d="M19 7V4a1 1 0 0 0-1-1H5a2 2 0 0 0 0 4h15a1 1 0 0 1 1 1v4h-3a2 2 0 0 0 0 4h3a1 1 0 0 0 1-1v-2a1 1 0 0 0-1-1" />
          <path d="M3 5v14a2 2 0 0 0 2 2h15a1 1 0 0 0 1-1v-4" />
        </svg>
      );
    case 'categories':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-6 w-6"
        >
          <rect x="3" y="3" width="7" height="7" rx="1.5" />
          <rect x="14" y="3" width="7" height="7" rx="1.5" />
          <rect x="14" y="14" width="7" height="7" rx="1.5" />
          <rect x="3" y="14" width="7" height="7" rx="1.5" />
        </svg>
      );
    case 'stats':
      return (
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={1.8}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-6 w-6"
        >
          <path d="M3 3v18h18" />
          <path d="m19 9-5 5-4-4-3 3" />
        </svg>
      );
  }
}

export function EmptyState({
  icon,
  title,
  description,
  action,
  compact = false,
  className = '',
}: EmptyStateProps) {
  const containerClass = compact
    ? 'rounded-2xl border border-dashed border-monei-border-strong bg-monei-elevated/45 px-4 py-6 text-center'
    : 'monei-card px-5 py-7 text-center';

  return (
    <section
      data-testid="empty-state"
      className={`${containerClass} ${className}`.trim()}
    >
      <div
        aria-hidden="true"
        className="mx-auto mb-3 flex h-12 w-12 items-center justify-center rounded-full border border-monei-border-strong bg-monei-elevated text-monei-lime"
      >
        <EmptyStateGraphic icon={icon} />
      </div>

      <h2 className={compact ? 'text-sm font-semibold text-monei-text' : 'text-lg font-semibold text-monei-text'}>
        {title}
      </h2>

      <p className={compact ? 'mt-1 text-xs leading-relaxed text-monei-muted' : 'mt-1.5 text-sm leading-relaxed text-monei-muted'}>
        {description}
      </p>

      {action ? (
        <div className="mt-4 flex justify-center">
          {action.to ? (
            <Link
              to={action.to}
              className="monei-btn-primary min-h-11 w-full px-4 py-3 text-sm sm:w-auto sm:min-w-56"
            >
              {action.label}
            </Link>
          ) : action.onClick ? (
            <button
              type="button"
              onClick={action.onClick}
              className="monei-btn-primary min-h-11 w-full px-4 py-3 text-sm sm:w-auto sm:min-w-56"
            >
              {action.label}
            </button>
          ) : null}
        </div>
      ) : null}
    </section>
  );
}
