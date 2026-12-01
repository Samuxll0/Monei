import { apiFetch } from '../../shared/api/httpClient';

export interface RegisterPayload {
  name: string;
  email: string;
  password: string;
}

export interface RegisterResponse {
  id: number;
  name: string;
  email: string;
  status: 'PENDING_VERIFICATION' | 'ACTIVE';
}

export interface MessageResponse {
  message: string;
}

export interface LoginPayload {
  email: string;
  password: string;
}

export interface AccessTokenResponse {
  accessToken: string;
}

export interface AuthUser {
  id: number;
  name: string;
  email: string;
  status: 'PENDING_VERIFICATION' | 'ACTIVE';
}

const MOUNT_REFRESH_DEDUPE_MS = 150;
const verifyPromises = new Map<string, Promise<MessageResponse>>();
let inFlightRefreshPromise: Promise<AccessTokenResponse> | null = null;
let recentMountRefresh: { promise: Promise<AccessTokenResponse>; expiresAt: number } | null = null;

export function registerUser(payload: RegisterPayload): Promise<RegisterResponse> {
  return apiFetch<RegisterResponse>('/api/v1/auth/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    skipAuthRefresh: true,
  });
}

export function verifyEmail(token: string): Promise<MessageResponse> {
  return apiFetch<MessageResponse>('/api/v1/auth/verify-email', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ token }),
    skipAuthRefresh: true,
  });
}

export function verifyEmailOnce(token: string): Promise<MessageResponse> {
  const existing = verifyPromises.get(token);
  if (existing) {
    return existing;
  }
  const promise = verifyEmail(token);
  verifyPromises.set(token, promise);
  return promise;
}

export function clearVerifyEmailCache(): void {
  verifyPromises.clear();
}

export function resendVerification(email: string): Promise<MessageResponse> {
  return apiFetch<MessageResponse>('/api/v1/auth/resend-verification', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
    skipAuthRefresh: true,
  });
}

export function loginUser(payload: LoginPayload): Promise<AccessTokenResponse> {
  return apiFetch<AccessTokenResponse>('/api/v1/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    skipAuthRefresh: true,
  });
}

export function logoutUser(): Promise<void> {
  return apiFetch<void>('/api/v1/auth/logout', {
    method: 'POST',
    skipAuthRefresh: true,
  });
}

export function forgotPassword(email: string): Promise<MessageResponse> {
  return apiFetch<MessageResponse>('/api/v1/auth/forgot-password', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
    skipAuthRefresh: true,
  });
}

export function resetPassword(payload: {
  token: string;
  newPassword: string;
}): Promise<MessageResponse> {
  return apiFetch<MessageResponse>('/api/v1/auth/reset-password', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
    skipAuthRefresh: true,
  });
}

export function refreshSession(): Promise<AccessTokenResponse> {
  return apiFetch<AccessTokenResponse>('/api/v1/auth/refresh', {
    method: 'POST',
    skipAuthRefresh: true,
  });
}

export function refreshSessionOnce(): Promise<AccessTokenResponse> {
  if (!inFlightRefreshPromise) {
    inFlightRefreshPromise = refreshSession().finally(() => {
      inFlightRefreshPromise = null;
    });
  }
  return inFlightRefreshPromise;
}

/**
 * Evita que el doble montaje de React StrictMode en desarrollo rote dos veces la misma cookie de refresh.
 */
export function restoreSessionOnMount(): Promise<AccessTokenResponse> {
  const now = Date.now();
  if (recentMountRefresh && now < recentMountRefresh.expiresAt) {
    return recentMountRefresh.promise;
  }
  const promise = refreshSessionOnce();
  recentMountRefresh = {
    promise,
    expiresAt: now + MOUNT_REFRESH_DEDUPE_MS,
  };
  return promise;
}

export function getCurrentUser(): Promise<AuthUser> {
  return apiFetch<AuthUser>('/api/v1/users/me');
}

export function clearAuthApiCache(): void {
  verifyPromises.clear();
  inFlightRefreshPromise = null;
  recentMountRefresh = null;
}
