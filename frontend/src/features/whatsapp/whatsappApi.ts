import { apiFetch } from '../../shared/api/httpClient';

export interface WhatsAppLinkStatus {
  linked: boolean;
  status: 'UNLINKED' | 'PENDING' | 'LINKED';
  maskedPhone: string | null;
  linkedAt: string | null;
  pendingCodeExpiresAt: string | null;
  botPhoneNumber: string | null;
}

export interface WhatsAppLinkCode {
  code: string;
  expiresAt: string;
  expiresInSeconds: number;
  botPhoneNumber: string | null;
}

export const WHATSAPP_LINK_QUERY_KEY = ['whatsapp', 'link'] as const;

export function getWhatsAppLinkStatus(): Promise<WhatsAppLinkStatus> {
  return apiFetch<WhatsAppLinkStatus>('/api/v1/whatsapp/link', {
    method: 'GET',
  });
}

export function generateWhatsAppLinkCode(): Promise<WhatsAppLinkCode> {
  return apiFetch<WhatsAppLinkCode>('/api/v1/whatsapp/link-code', {
    method: 'POST',
  });
}

export function unlinkWhatsApp(): Promise<void> {
  return apiFetch<void>('/api/v1/whatsapp/link', {
    method: 'DELETE',
  });
}
