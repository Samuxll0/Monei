import type { ThemeOption } from '../../features/settings/settingsApi';

export const THEME_STORAGE_KEY = 'monei-theme';
export const LIGHT_THEME_COLOR = '#f5f7f4';
export const DARK_THEME_COLOR = '#0b0d0c';

export const PUBLIC_AUTH_PATHS = [
  '/login',
  '/registro',
  '/revisa-tu-correo',
  '/verificar',
  '/recuperar',
  '/restablecer',
] as const;

export function isThemeOption(value: unknown): value is ThemeOption {
  return value === 'LIGHT' || value === 'DARK' || value === 'SYSTEM';
}

export function isPublicAuthPath(pathname: string): boolean {
  return PUBLIC_AUTH_PATHS.some((path) => pathname === path || pathname.startsWith(`${path}/`));
}

export function readStoredTheme(): ThemeOption | null {
  if (typeof window === 'undefined') {
    return null;
  }
  try {
    const raw = window.localStorage.getItem(THEME_STORAGE_KEY);
    return isThemeOption(raw) ? raw : null;
  } catch {
    return null;
  }
}

export function writeStoredTheme(theme: ThemeOption): void {
  if (typeof window === 'undefined') {
    return;
  }
  try {
    window.localStorage.setItem(THEME_STORAGE_KEY, theme);
  } catch {
    // Ignora bloqueos de almacenamiento del navegador.
  }
}

export function clearStoredTheme(): void {
  if (typeof window === 'undefined') {
    return;
  }
  try {
    window.localStorage.removeItem(THEME_STORAGE_KEY);
  } catch {
    // Ignora bloqueos de almacenamiento del navegador.
  }
}

export function getSystemPrefersDark(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return false;
  }
  return Boolean(window.matchMedia('(prefers-color-scheme: dark)')?.matches);
}

export function resolveEffectiveTheme(
  theme: ThemeOption,
  systemPrefersDark: boolean = getSystemPrefersDark(),
): 'light' | 'dark' {
  if (theme === 'DARK') {
    return 'dark';
  }
  if (theme === 'LIGHT') {
    return 'light';
  }
  return systemPrefersDark ? 'dark' : 'light';
}

export function applyThemeToDocument(theme: ThemeOption): 'light' | 'dark' {
  const resolved = resolveEffectiveTheme(theme);
  if (typeof document === 'undefined') {
    return resolved;
  }

  const root = document.documentElement;
  root.classList.toggle('dark', resolved === 'dark');
  root.dataset.theme = resolved;
  root.style.colorScheme = resolved;

  const metaThemeColor = document.querySelector('meta[name="theme-color"]');
  if (metaThemeColor) {
    metaThemeColor.setAttribute(
      'content',
      resolved === 'dark' ? DARK_THEME_COLOR : LIGHT_THEME_COLOR,
    );
  }

  return resolved;
}

export function subscribeToSystemThemeChange(listener: (prefersDark: boolean) => void): () => void {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return () => {};
  }
  const mediaQuery = window.matchMedia('(prefers-color-scheme: dark)');
  if (!mediaQuery || typeof mediaQuery.addEventListener !== 'function') {
    return () => {};
  }
  const handleChange = (event: MediaQueryListEvent) => {
    listener(event.matches);
  };

  mediaQuery.addEventListener('change', handleChange);
  return () => mediaQuery.removeEventListener('change', handleChange);
}
