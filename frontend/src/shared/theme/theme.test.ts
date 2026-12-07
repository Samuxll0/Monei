import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  applyThemeToDocument,
  clearStoredTheme,
  DARK_THEME_COLOR,
  LIGHT_THEME_COLOR,
  readStoredTheme,
  subscribeToSystemThemeChange,
  THEME_STORAGE_KEY,
  writeStoredTheme,
} from './theme';

function mockMatchMedia(initialMatches: boolean) {
  let matches = initialMatches;
  const listeners = new Set<(event: MediaQueryListEvent) => void>();

  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    configurable: true,
    value: vi.fn().mockImplementation((query: string) => ({
      matches,
      media: query,
      onchange: null,
      addEventListener: (_: string, listener: (event: MediaQueryListEvent) => void) => {
        listeners.add(listener);
      },
      removeEventListener: (_: string, listener: (event: MediaQueryListEvent) => void) => {
        listeners.delete(listener);
      },
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  });

  return {
    setMatches(next: boolean) {
      matches = next;
      const event = { matches: next } as MediaQueryListEvent;
      for (const listener of listeners) {
        listener(event);
      }
    },
  };
}

describe('theme helper (HU-8.3)', () => {
  beforeEach(() => {
    localStorage.clear();
    document.documentElement.classList.remove('dark');
    delete document.documentElement.dataset.theme;
    document.head.innerHTML = '<meta name="theme-color" content="#0B0D0C" />';
  });

  afterEach(() => {
    localStorage.clear();
    document.documentElement.classList.remove('dark');
    vi.restoreAllMocks();
  });

  it('aplica clase dark, dataset y theme-color para DARK y LIGHT', () => {
    mockMatchMedia(false);

    expect(applyThemeToDocument('DARK')).toBe('dark');
    expect(document.documentElement.classList.contains('dark')).toBe(true);
    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(
      document.querySelector('meta[name="theme-color"]')?.getAttribute('content'),
    ).toBe(DARK_THEME_COLOR);

    expect(applyThemeToDocument('LIGHT')).toBe('light');
    expect(document.documentElement.classList.contains('dark')).toBe(false);
    expect(document.documentElement.dataset.theme).toBe('light');
    expect(
      document.querySelector('meta[name="theme-color"]')?.getAttribute('content'),
    ).toBe(LIGHT_THEME_COLOR);
  });

  it('sigue prefers-color-scheme en modo SYSTEM y reacciona a cambios del sistema', () => {
    const controller = mockMatchMedia(true);

    expect(applyThemeToDocument('SYSTEM')).toBe('dark');
    expect(document.documentElement.classList.contains('dark')).toBe(true);

    const unsubscribe = subscribeToSystemThemeChange(() => {
      applyThemeToDocument('SYSTEM');
    });

    controller.setMatches(false);
    expect(document.documentElement.classList.contains('dark')).toBe(false);
    expect(document.documentElement.dataset.theme).toBe('light');

    unsubscribe();
  });

  it('persiste y limpia únicamente la clave monei-theme en localStorage', () => {
    writeStoredTheme('DARK');
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe('DARK');
    expect(readStoredTheme()).toBe('DARK');
    expect(Object.keys(localStorage)).toEqual(['monei-theme']);

    clearStoredTheme();
    expect(readStoredTheme()).toBeNull();
  });
});
