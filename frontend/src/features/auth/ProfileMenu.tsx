import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useOptionalAuth } from './useAuth';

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

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={() => setIsOpen((prev) => !prev)}
        aria-expanded={isOpen}
        aria-haspopup="menu"
        aria-label="Menú de perfil"
        className="inline-flex min-h-11 max-w-44 items-center gap-2 rounded-xl border border-slate-300 bg-white px-3.5 py-2 text-sm font-semibold text-slate-800 shadow-xs transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
      >
        <span className="truncate">{user.name}</span>
        <span aria-hidden="true" className="text-xs text-slate-500">
          {isOpen ? '▲' : '▼'}
        </span>
      </button>

      {isOpen ? (
        <div
          role="menu"
          aria-label="Opciones de cuenta"
          className="absolute right-0 z-20 mt-2 w-64 max-w-[calc(100vw-2rem)] rounded-2xl border border-slate-200 bg-white p-3 shadow-lg"
        >
          <div className="border-b border-slate-100 px-2 pb-3">
            <p className="text-sm font-semibold text-slate-900">{user.name}</p>
            <p className="break-all text-xs text-slate-600">{user.email}</p>
          </div>

          <div className="space-y-1 pt-2">
            <Link
              to="/cuentas"
              role="menuitem"
              onClick={() => setIsOpen(false)}
              className="flex min-h-11 w-full items-center rounded-xl px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Mis cuentas
            </Link>
            <Link
              to="/categorias"
              role="menuitem"
              onClick={() => setIsOpen(false)}
              className="flex min-h-11 w-full items-center rounded-xl px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Categorías
            </Link>
            <Link
              to="/perfil"
              role="menuitem"
              onClick={() => setIsOpen(false)}
              className="flex min-h-11 w-full items-center rounded-xl px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Mi perfil
            </Link>
            <button
              type="button"
              role="menuitem"
              onClick={() => void handleLogout()}
              disabled={isLoggingOut}
              className="min-h-11 w-full rounded-xl bg-red-50 px-4 py-2.5 text-left text-sm font-semibold text-red-700 transition hover:bg-red-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
            >
              {isLoggingOut ? 'Cerrando sesión…' : 'Cerrar sesión'}
            </button>
          </div>
        </div>
      ) : null}
    </div>
  );
}
