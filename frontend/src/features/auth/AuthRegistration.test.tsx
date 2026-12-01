import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { clearVerifyEmailCache } from './authApi';
import { CheckEmailPage } from './CheckEmailPage';
import { RegisterPage } from './RegisterPage';
import { VerifyEmailPage } from './VerifyEmailPage';

function renderAuthRoutes(initialEntry: string | { pathname: string; state?: unknown }) {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <Routes>
        <Route path="/registro" element={<RegisterPage />} />
        <Route path="/revisa-tu-correo" element={<CheckEmailPage />} />
        <Route path="/verificar" element={<VerifyEmailPage />} />
        <Route path="/login" element={<p>Pantalla de inicio de sesión</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('Flujo de registro y verificación (HU-2.1)', () => {
  afterEach(() => {
    clearVerifyEmailCache();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('muestra errores de validación en español y configura inputMode="email"', async () => {
    const user = userEvent.setup();
    renderAuthRoutes('/registro');

    const emailInput = screen.getByLabelText('Correo electrónico');
    expect(emailInput).toHaveAttribute('inputMode', 'email');

    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }));

    expect(await screen.findByText('Ingresa tu nombre.')).toBeInTheDocument();
    expect(screen.getByText('Ingresa tu correo.')).toBeInTheDocument();
    expect(screen.getByText('La contraseña debe tener al menos 8 caracteres.')).toBeInTheDocument();
    expect(screen.getByText('Confirma tu contraseña.')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Nombre'), 'Ana');
    await user.type(emailInput, 'ana@mail.com');
    await user.type(screen.getByLabelText('Contraseña'), 'ClaveSegura123');
    await user.type(screen.getByLabelText('Confirmar contraseña'), 'OtraClave123');
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }));

    expect(await screen.findByText('Las contraseñas no coinciden.')).toBeInTheDocument();
  });

  it('envía el registro válido y redirige a /revisa-tu-correo', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          id: 1,
          name: 'Ana',
          email: 'ana@mail.com',
          status: 'PENDING_VERIFICATION',
        }),
        { status: 201, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderAuthRoutes('/registro');

    await user.type(screen.getByLabelText('Nombre'), 'Ana');
    await user.type(screen.getByLabelText('Correo electrónico'), 'ana@mail.com');
    await user.type(screen.getByLabelText('Contraseña'), 'ClaveSegura123');
    await user.type(screen.getByLabelText('Confirmar contraseña'), 'ClaveSegura123');
    await user.click(screen.getByRole('button', { name: 'Crear cuenta' }));

    expect(await screen.findByRole('heading', { name: 'Revisa tu correo' })).toBeInTheDocument();
    expect(screen.getByText('ana@mail.com')).toBeInTheDocument();
    expect(screen.getByText(/carpeta de/i)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Usar otro correo' })).toHaveAttribute('href', '/registro');
  });

  it('muestra cuenta regresiva de 60 s en /revisa-tu-correo y permite reenviar cuando termina', async () => {
    vi.useFakeTimers();
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          message: 'Si el correo está registrado y pendiente de verificación, enviamos un nuevo enlace.',
        }),
        { status: 202, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderAuthRoutes({ pathname: '/revisa-tu-correo', state: { email: 'ana@mail.com' } });

    const resendBtn = screen.getByRole('button', { name: /Reenviar correo/i });
    expect(resendBtn).toBeDisabled();
    expect(resendBtn).toHaveTextContent('Reenviar correo (60 s)');

    act(() => {
      vi.advanceTimersByTime(60_000);
    });

    expect(resendBtn).toBeEnabled();
    expect(resendBtn).toHaveTextContent('Reenviar correo');

    await act(async () => {
      fireEvent.click(resendBtn);
    });

    expect(
      screen.getByText(
        'Si el correo está registrado y pendiente de verificación, enviamos un nuevo enlace.',
      ),
    ).toBeInTheDocument();
  });

  it('muestra éxito en /verificar con enlace válido y botón a /login', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify({ message: 'Correo verificado, ya puedes iniciar sesión.' }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    renderAuthRoutes('/verificar?token=token-valido-123');

    expect(await screen.findByText('Correo verificado, ya puedes iniciar sesión')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Iniciar sesión' })).toHaveAttribute('href', '/login');
  });

  it('muestra mensaje de enlace vencido o usado en /verificar con opción para pedir otro', async () => {
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(
        JSON.stringify({
          code: 'VERIFICATION_TOKEN_INVALID',
          message: 'El enlace de verificación venció. Solicita uno nuevo.',
          details: [],
        }),
        { status: 400, headers: { 'Content-Type': 'application/json' } },
      ),
    );

    renderAuthRoutes('/verificar?token=token-vencido');

    await waitFor(() => {
      expect(screen.getByText('El enlace venció o ya se usó')).toBeInTheDocument();
    });
    expect(
      screen.getByText('El enlace de verificación venció. Solicita uno nuevo.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Pedir otro enlace' })).toHaveAttribute(
      'href',
      '/revisa-tu-correo',
    );
  });
});
