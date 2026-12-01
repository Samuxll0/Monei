import { useQueryClient } from '@tanstack/react-query';
import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { setAccessToken, setAuthRefreshHandler } from '../../shared/api/httpClient';
import {
  clearAuthApiCache,
  getCurrentUser,
  loginUser,
  logoutUser,
  refreshSessionOnce,
  restoreSessionOnMount,
  type AuthUser,
} from './authApi';
import { AuthContext, type AuthContextValue } from './useAuth';

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<AuthUser | null>(null);
  const [isRestoring, setIsRestoring] = useState(true);

  const clearSession = useCallback(() => {
    clearAuthApiCache();
    setAccessToken(null);
    setUser(null);
  }, []);

  useEffect(() => {
    let cancelled = false;

    setAuthRefreshHandler(async () => {
      try {
        const response = await refreshSessionOnce();
        setAccessToken(response.accessToken);
        return response.accessToken;
      } catch {
        setAccessToken(null);
        if (!cancelled) {
          setUser(null);
        }
        return null;
      }
    });

    async function bootstrapSession() {
      try {
        const { accessToken } = await restoreSessionOnMount();
        if (cancelled) {
          return;
        }
        setAccessToken(accessToken);
        const currentUser = await getCurrentUser();
        if (!cancelled) {
          setUser(currentUser);
        }
      } catch {
        setAccessToken(null);
        if (!cancelled) {
          setUser(null);
        }
      } finally {
        if (!cancelled) {
          setIsRestoring(false);
        }
      }
    }

    void bootstrapSession();

    return () => {
      cancelled = true;
      setAuthRefreshHandler(null);
    };
  }, []);

  const login = useCallback(async (email: string, password: string): Promise<AuthUser> => {
    const { accessToken } = await loginUser({ email, password });
    setAccessToken(accessToken);
    try {
      const currentUser = await getCurrentUser();
      setUser(currentUser);
      return currentUser;
    } catch (error) {
      setAccessToken(null);
      setUser(null);
      throw error;
    }
  }, []);

  const logout = useCallback(async (): Promise<void> => {
    try {
      await logoutUser();
    } catch {
      // Prioriza limpiar memoria y caché del equipo compartido aunque falle la red.
    } finally {
      clearAuthApiCache();
      setAccessToken(null);
      setUser(null);
      await queryClient.cancelQueries();
      queryClient.clear();
    }
  }, [queryClient]);

  const updateUser = useCallback((updatedUser: AuthUser) => {
    setUser(updatedUser);
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      isAuthenticated: user !== null,
      isRestoring,
      login,
      logout,
      updateUser,
      clearSession,
    }),
    [user, isRestoring, login, logout, updateUser, clearSession],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
