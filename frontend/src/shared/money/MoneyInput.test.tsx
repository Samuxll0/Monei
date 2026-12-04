import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { MoneyInput } from './MoneyInput';

function ControlledMoneyInput({
  initialValue = '',
  onNormalizedChange,
  error,
}: {
  initialValue?: string;
  onNormalizedChange?: (value: string) => void;
  error?: string;
}) {
  const [value, setValue] = useState(initialValue);
  return (
    <MoneyInput
      id="amount"
      label="Monto"
      currency="COP"
      value={value}
      error={error}
      onChange={(next) => {
        setValue(next);
        onNormalizedChange?.(next);
      }}
    />
  );
}

describe('MoneyInput', () => {
  it('usa inputMode decimal, tabular-nums, min-w-0 y formatea miles en vivo', async () => {
    const user = userEvent.setup();
    const handleChange = vi.fn();
    render(<ControlledMoneyInput onNormalizedChange={handleChange} />);

    const input = screen.getByLabelText('Monto') as HTMLInputElement;
    expect(input).toHaveAttribute('inputmode', 'decimal');
    expect(input).toHaveClass('tabular-nums', 'min-w-0');

    await user.type(input, '20000,50');
    expect(input.value).toBe('20.000,50');
    expect(handleChange).toHaveBeenLastCalledWith('20000.50');
  });

  it('permite pegar montos con simbolo de moneda y separadores colombianos', async () => {
    const user = userEvent.setup();
    const handleChange = vi.fn();
    render(<ControlledMoneyInput onNormalizedChange={handleChange} />);

    const input = screen.getByLabelText('Monto') as HTMLInputElement;
    await user.click(input);
    await user.paste('$ 20.000,50');

    expect(input.value).toBe('20.000,50');
    expect(handleChange).toHaveBeenLastCalledWith('20000.50');
  });

  it('sincroniza valor inicial normalizado y expone errores accesibles sin redondear entradas invalidas', async () => {
    const user = userEvent.setup();
    const handleChange = vi.fn();
    render(
      <ControlledMoneyInput
        initialValue="15000"
        onNormalizedChange={handleChange}
        error="Ingresa como máximo 2 decimales."
      />,
    );

    const input = screen.getByLabelText('Monto') as HTMLInputElement;
    expect(input.value).toBe('15.000');
    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByText('Ingresa como máximo 2 decimales.')).toBeInTheDocument();

    await user.clear(input);
    await user.type(input, '1e5');
    expect(input.value).toBe('1e5');
    expect(handleChange).toHaveBeenLastCalledWith('1e5');

    await user.clear(input);
    await user.type(input, '10,123');
    expect(input.value).toBe('10,123');
    expect(handleChange).toHaveBeenLastCalledWith('10.123');
  });
});
