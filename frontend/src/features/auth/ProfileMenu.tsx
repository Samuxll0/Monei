import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useOptionalAuth } from './useAuth';

function getInitials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) {
    return 'M';
  }
  if (parts.length === 1) {
    return parts[0]!.slice(0, 2).toUpperCase();
  }
  return `${parts[0]!.charAt(0)}${parts[1]!.charAt(0)}`.toUpperCase();
}

export function ProfileMenu() {
  const auth = useOptionalAuth();
  const navigate = useNavigate();
  const containerRef = useRef<HTMLDivElement>(null);

  const [isOpen, setIsOpen] = useState(false);
  const [isLoggingOut, setIsLoggingOut] = useState(false);

  useEffect(() => {
    if (!isOpen) {
      return;
    }

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setIsOpen(false);
      }
    };

    const handleClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };

    document.addEventListener('keydown', handleKeyDown);
    document.addEventListener('mousedown', handleClickOutside);
    return () => {
      document.removeEventListener('keydown', handleKeyDown);
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [isOpen]);

  const user = auth?.user;
  if (!auth || !user) {
    return null;
  }

  const handleLogout = async () => {
    setIsLoggingOut(true);
    try {
      await auth.logout();
      setIsOpen(false);
      navigate('/login', { replace: true });
    } finally {
      setIsLoggingOut(false);
    }
  };

  const initials = getInitials(user.name);

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={() => setIsOpen((prev) => !prev)}
        aria-expanded={isOpen}
        aria-haspopup="menu"
        aria-label="Menú de perfil"
        className="inline-flex min-h-11 max-w-48 items-center gap-2 rounded-full border border-monei-border-strong bg-monei-surface px-2.5 py-1.5 text-sm font-semibold text-monei-text transition hover:bg-monei-elevated focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
      >
        <span
          aria-hidden="true"
          className="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-full border border-monei-lime/45 bg-monei-forest text-xs font-bold text-monei-lime"
        >
          {initials}
        </span>
        <span className="truncate">{user.name}</span>
        <span aria-hidden="true" className="pr-1 text-[10px] text-monei-muted">
          {isOpen ? '▲' : '▼'}
        </span>
      </button>

      {isOpen ? (
        <div
          role="menu"
          aria-label="Opciones de cuenta"
          className="monei-card-elevated absolute right-0 z-20 mt-2 w-64 max-w-[calc(100vw-2rem)] p-3"
        >
          <div className="flex items-center gap-3 border-b border-monei-border px-2 pb-3">
            <span
              aria-hidden="true"
              className="inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-monei-lime/45 bg-monei-forest text-sm font-bold text-monei-lime"
            >
              {initials}
            </span>
            <div className="min-w-0">
              <p className="truncate text-sm font-semibold text-monei-text">{user.name}</p>
              <p className="break-all text-xs text-monei-muted">{user.email}</p>
            </div>
          </div>

          <div className="space-y-1 pt-2">
            <Link
              to="/cuentas"
              role="menuitem"
              onClick={() => setIsOpen(false)}
              className="flex min-h-11 w-full items-center gap-2.5 rounded-2xl px-3.5 py-2.5 text-sm font-semibold text-monei-text transition hover:bg-monei-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
            >
              <svg
                aria-hidden="true"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2}
                strokeLinecap="round"
                strokeLinejoin="round"
                className="h-4 w-4 text-monei-lime"
              >
                <rect width="20" height="14" x="2" y="5" rx="2" />
                <path d="M2 10h20" />
              </svg>
              <span>Mis cuentas</span>
            </Link>
            <Link
              to="/categorias"
              role="menuitem"
              onClick={() => setIsOpen(false)}
              className="flex min-h-11 w-full items-center gap-2.5 rounded-2xl px-3.5 py-2.5 text-sm font-semibold text-monei-text transition hover:bg-monei-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
            >
              <svg
                aria-hidden="true"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2}
                strokeLinecap="round"
                strokeLinejoin="round"
                className="h-4 w-4 text-monei-lime"
              >
                <path d="M12 2H2v10l9.29 9.29c.94.94 2.48.94 3.42 0l6.58-6.58c.94-.94.94-2.48 0-3.42L12 2Z" />
                <path d="M7 7h.01" />
              </svg>
              <span>Categorías</span>
            </Link>
            <Link
              to="/perfil"
              role="menuitem"
              onClick={() => setIsOpen(false)}
              className="flex min-h-11 w-full items-center gap-2.5 rounded-2xl px-3.5 py-2.5 text-sm font-semibold text-monei-text transition hover:bg-monei-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
            >
              <svg
                aria-hidden="true"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2}
                strokeLinecap="round"
                strokeLinejoin="round"
                className="h-4 w-4 text-monei-lime"
              >
                <circle cx="12" cy="8" r="4" />
                <path d="M4 20a8 8 0 0 1 16 0" />
              </svg>
              <span>Mi perfil</span>
            </Link>
            <Link
              to="/configuracion"
              role="menuitem"
              onClick={() => setIsOpen(false)}
              className="flex min-h-11 w-full items-center gap-2.5 rounded-2xl px-3.5 py-2.5 text-sm font-semibold text-monei-text transition hover:bg-monei-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
            >
              <svg
                aria-hidden="true"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2}
                strokeLinecap="round"
                strokeLinejoin="round"
                className="h-4 w-4 text-monei-lime"
              >
                <circle cx="12" cy="12" r="3" />
                <path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1Z" />
              </svg>
              <span>Configuración</span>
            </Link>
            <button
              type="button"
              role="menuitem"
              onClick={() => void handleLogout()}
              disabled={isLoggingOut}
              className="monei-btn-danger min-h-11 w-full justify-start gap-2.5 px-3.5 py-2.5 text-left text-sm"
            >
              <svg
                aria-hidden="true"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                strokeWidth={2}
                strokeLinecap="round"
                strokeLinejoin="round"
                className="h-4 w-4"
              >
                <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
                <polyline points="16 17 21 12 16 7" />
                <line x1="21" x2="9" y1="12" y2="12" />
              </svg>
              <span>{isLoggingOut ? 'Cerrando sesión…' : 'Cerrar sesión'}</span>
            </button>
          </div>
        </div>
      ) : null}
    </div>
  );
}
