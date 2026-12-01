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

const verifyPromises = new Map<string, Promise<MessageResponse>>();

export function registerUser(payload: RegisterPayload): Promise<RegisterResponse> {
  return apiFetch<RegisterResponse>('/api/v1/auth/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function verifyEmail(token: string): Promise<MessageResponse> {
  return apiFetch<MessageResponse>('/api/v1/auth/verify-email', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ token }),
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
  });
}
