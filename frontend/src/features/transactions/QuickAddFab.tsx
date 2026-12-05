import { Link } from 'react-router-dom';

export function QuickAddFab() {
  return (
    <Link
      to="/movimientos/nuevo"
      aria-label="Registrar movimiento"
      title="Registrar movimiento"
      className="fixed right-5 bottom-6 z-30 inline-flex h-14 w-14 items-center justify-center rounded-[18px] bg-monei-lime text-monei-bg shadow-[var(--monei-shadow-lime)] transition hover:bg-monei-lime-hover focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
    >
      <svg
        aria-hidden="true"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth={2.5}
        strokeLinecap="round"
        strokeLinejoin="round"
        className="h-7 w-7"
      >
        <path d="M12 5v14" />
        <path d="M5 12h14" />
      </svg>
    </Link>
  );
}
