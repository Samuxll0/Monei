import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAuthSessionState } from '../../shared/api/httpClient';
import { clearAuthApiCache } from '../auth/authApi';
import { AuthProvider } from '../auth/AuthContext';
import { RutaProtegida } from '../auth/RutaProtegida';
import { SettingsProvider } from '../settings/SettingsContext';
import { WhatsAppLinkPage } from './WhatsAppLinkPage';

function renderWhatsAppLinkPage() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <SettingsProvider>
          <MemoryRouter initialEntries={['/configuracion/whatsapp']}>
            <Routes>
              <Route element={<RutaProtegida />}>
                <Route path="/configuracion/whatsapp" element={<WhatsAppLinkPage />} />
                <Route path="/configuracion" element={<h1>Configuración</h1>} />
              </Route>
              <Route path="/login" element={<h1>Inicia sesión</h1>} />
            </Routes>
          </MemoryRouter>
        </SettingsProvider>
      </AuthProvider>
    </QueryClientProvider>,
  );
}

function buildJsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function defaultSettingsResponse() {
  return buildJsonResponse({
    mainCurrency: 'COP',
    dateFormat: 'DD/MM/YYYY',
    monthStartDay: 1,
    theme: 'SYSTEM',
    onboardingCompleted: true,
    tutorialDismissed: true,
  });
}

describe('WhatsAppLinkPage (HU-11.3)', () => {
  beforeEach(() => {
    clearAuthSessionState();
    clearAuthApiCache();
    localStorage.clear();
    sessionStorage.clear();
  });

  afterEach(() => {
    cleanup();
    clearAuthSessionState();
    clearAuthApiCache();
    vi.restoreAllMocks();
  });

  it('muestra estado de carga y permite reintentar cuando falla la consulta inicial', async () => {
    const user = userEvent.setup();
    let linkCallCount = 0;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      if (url === '/api/v1/auth/refresh') {
        return buildJsonResponse({ accessToken: 'jwt-activo' });
      }
      if (url === '/api/v1/users/me') {
        return buildJsonResponse({
          id: 1,
          name: 'Ana Gómez',
          email: 'ana@mail.com',
          status: 'ACTIVE',
        });
      }
      if (url === '/api/v1/settings') {
        return defaultSettingsResponse();
      }
      if (url === '/api/v1/whatsapp/link') {
        linkCallCount += 1;
        if (linkCallCount === 1) {
          return buildJsonResponse(
            { code: 'SERVER_ERROR', message: 'Error temporal consultando WhatsApp.' },
            500,
          );
        }
        return buildJsonResponse({
          linked: false,
          status: 'UNLINKED',
          maskedPhone: null,
          linkedAt: null,
          pendingCodeExpiresAt: null,
          botPhoneNumber: '+573000000000',
        });
      }
      return buildJsonResponse({ code: 'NOT_FOUND', message: 'No encontrado' }, 404);
    });

    renderWhatsAppLinkPage();

    expect(
      await screen.findByText('No pudimos consultar tu vinculación de WhatsApp'),
    ).toBeInTheDocument();
    expect(screen.getByText('Error temporal consultando WhatsApp.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reintentar' }));

    expect(await screen.findByText('Sin vincular')).toBeInTheDocument();
    expect(
      screen.getByRole('button', { name: 'Generar código de vinculación' }),
    ).toBeInTheDocument();
  });

  it('genera código temporal con cuenta regresiva, instrucciones y permite regenerar', async () => {
    const user = userEvent.setup();
    let codeIndex = 0;
    let currentStatus: 'UNLINKED' | 'PENDING' = 'UNLINKED';
    let currentExpiresAt: string | null = null;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = (init?.method ?? 'GET').toUpperCase();

      if (url === '/api/v1/auth/refresh') {
        return buildJsonResponse({ accessToken: 'jwt-activo' });
      }
      if (url === '/api/v1/users/me') {
        return buildJsonResponse({
          id: 1,
          name: 'Ana Gómez',
          email: 'ana@mail.com',
          status: 'ACTIVE',
        });
      }
      if (url === '/api/v1/settings') {
        return defaultSettingsResponse();
      }
      if (url === '/api/v1/whatsapp/link' && method === 'GET') {
        return buildJsonResponse({
          linked: false,
          status: currentStatus,
          maskedPhone: null,
          linkedAt: null,
          pendingCodeExpiresAt: currentExpiresAt,
          botPhoneNumber: '+573000000000',
        });
      }
      if (url === '/api/v1/whatsapp/link-code' && method === 'POST') {
        codeIndex += 1;
        currentStatus = 'PENDING';
        currentExpiresAt = new Date(Date.now() + 600_000).toISOString();
        return buildJsonResponse({
          code: codeIndex === 1 ? '482910' : '773311',
          expiresAt: currentExpiresAt,
          expiresInSeconds: 600,
          botPhoneNumber: '+573000000000',
        });
      }
      return buildJsonResponse({ code: 'NOT_FOUND', message: 'No encontrado' }, 404);
    });

    renderWhatsAppLinkPage();

    const generateBtn = await screen.findByRole('button', {
      name: 'Generar código de vinculación',
    });
    await user.click(generateBtn);

    expect(await screen.findByTestId('whatsapp-link-code')).toHaveTextContent('482910');
    expect(screen.getByText('+573000000000')).toBeInTheDocument();
    expect(screen.getByRole('timer')).toHaveTextContent(/Expira en (09:5\d|10:00)/);

    await user.click(screen.getByRole('button', { name: 'Generar nuevo código' }));

    await waitFor(() => {
      expect(screen.getByTestId('whatsapp-link-code')).toHaveTextContent('773311');
    });
  });

  it('muestra número enmascarado cuando está vinculado y permite desvincular con confirmación', async () => {
    const user = userEvent.setup();
    let linked = true;

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input, init) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = (init?.method ?? 'GET').toUpperCase();

      if (url === '/api/v1/auth/refresh') {
        return buildJsonResponse({ accessToken: 'jwt-activo' });
      }
      if (url === '/api/v1/users/me') {
        return buildJsonResponse({
          id: 1,
          name: 'Ana Gómez',
          email: 'ana@mail.com',
          status: 'ACTIVE',
        });
      }
      if (url === '/api/v1/settings') {
        return defaultSettingsResponse();
      }
      if (url === '/api/v1/whatsapp/link' && method === 'GET') {
        return buildJsonResponse(
          linked
            ? {
                linked: true,
                status: 'LINKED',
                maskedPhone: '+57***4567',
                linkedAt: '2026-12-13T18:00:00Z',
                pendingCodeExpiresAt: null,
                botPhoneNumber: '+573000000000',
              }
            : {
                linked: false,
                status: 'UNLINKED',
                maskedPhone: null,
                linkedAt: null,
                pendingCodeExpiresAt: null,
                botPhoneNumber: '+573000000000',
              },
        );
      }
      if (url === '/api/v1/whatsapp/link' && method === 'DELETE') {
        linked = false;
        return new Response(null, { status: 204 });
      }
      return buildJsonResponse({ code: 'NOT_FOUND', message: 'No encontrado' }, 404);
    });

    renderWhatsAppLinkPage();

    expect(await screen.findByText('Número vinculado')).toBeInTheDocument();
    expect(screen.getByText('+57***4567')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Desvincular WhatsApp' }));
    expect(
      screen.getByRole('dialog', { name: 'Confirmar desvinculación de WhatsApp' }),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Sí, desvincular' }));

    expect(await screen.findByText('Sin vincular')).toBeInTheDocument();
    expect(
      screen.getByText('Tu número de WhatsApp quedó desvinculado.'),
    ).toBeInTheDocument();
  });
});
