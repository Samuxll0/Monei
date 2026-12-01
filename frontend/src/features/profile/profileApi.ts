import { apiFetch } from '../../shared/api/httpClient';
import type { AuthUser, MessageResponse } from '../auth/authApi';

export interface ChangePasswordPayload {
  currentPassword: string;
  newPassword: string;
}

export function updateProfileName(name: string): Promise<AuthUser> {
  return apiFetch<AuthUser>('/api/v1/users/me', {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ name }),
  });
}

export function changePassword(payload: ChangePasswordPayload): Promise<MessageResponse> {
  return apiFetch<MessageResponse>('/api/v1/users/me/password', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}
