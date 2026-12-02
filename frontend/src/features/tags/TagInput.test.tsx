import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { TagInput } from './TagInput';

function TagInputHarness({ initial = [] }: { initial?: string[] }) {
  const [tags, setTags] = useState<string[]>(initial);
  return (
    <div>
      <TagInput value={tags} onChange={setTags} />
      <p data-testid="tags-json">{JSON.stringify(tags)}</p>
    </div>
  );
}

function renderTagInput(initial: string[] = []) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <TagInputHarness initial={initial} />
    </QueryClientProvider>,
  );
}

describe('Etiquetas con autocompletado y chips (HU-4.5)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('crea chips con Enter y coma, normaliza, ignora duplicados y permite quitarlos', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify([]), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    renderTagInput();

    const input = screen.getByLabelText('Etiquetas');
    await user.type(input, '#Viaje{enter}');
    expect(screen.getByTestId('tags-json')).toHaveTextContent('["viaje"]');

    await user.type(input, 'VÍAJE{enter}');
    expect(screen.getByTestId('tags-json')).toHaveTextContent('["viaje"]');

    await user.type(input, 'Cumpleaños,');
    expect(screen.getByTestId('tags-json')).toHaveTextContent('["viaje","cumpleaños"]');
    expect(screen.getByText('2 / 10')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Quitar etiqueta viaje' }));
    expect(screen.getByTestId('tags-json')).toHaveTextContent('["cumpleaños"]');
  });

  it('consulta autocompletado en GET /api/v1/tags y permite elegir una sugerencia', async () => {
    const user = userEvent.setup();
    const requestedUrls: string[] = [];

    vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = typeof input === 'string' ? input : input.toString();
      requestedUrls.push(url);
      if (url === '/api/v1/tags') {
        return new Response(
          JSON.stringify([
            { id: 1, name: 'cumpleaños' },
            { id: 2, name: 'viaje' },
          ]),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        );
      }
      if (url === '/api/v1/tags?q=cum') {
        return new Response(JSON.stringify([{ id: 1, name: 'cumpleaños' }]), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        });
      }
      throw new Error(`Unexpected fetch: ${url}`);
    });

    renderTagInput();

    const input = screen.getByLabelText('Etiquetas');
    await user.type(input, 'cum');

    await waitFor(() => {
      expect(requestedUrls).toContain('/api/v1/tags?q=cum');
    });

    const listbox = await screen.findByRole('listbox', { name: 'Sugerencias de etiquetas' });
    await user.click(within(listbox).getByRole('button', { name: '#cumpleaños' }));

    expect(screen.getByTestId('tags-json')).toHaveTextContent('["cumpleaños"]');
  });

  it('muestra error claro al superar 30 caracteres o el máximo de 10 etiquetas', async () => {
    const user = userEvent.setup();
    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify([]), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    renderTagInput(['t1', 't2', 't3', 't4', 't5', 't6', 't7', 't8', 't9', 't10']);
    const input = screen.getByLabelText('Etiquetas');

    await user.type(input, `${'a'.repeat(31)}{enter}`);
    expect(await screen.findByRole('alert')).toHaveTextContent('máximo 30 caracteres');

    await user.clear(input);
    await user.type(input, 'extra{enter}');
    expect(await screen.findByRole('alert')).toHaveTextContent('máximo 10 etiquetas');
  });
});
