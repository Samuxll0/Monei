import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { MoneyText } from './MoneyText';

describe('MoneyText', () => {
  it('renderiza signos, colores semanticos y tabular-nums segun el tipo', () => {
    render(
      <div>
        <MoneyText amount={20000} type="EXPENSE" />
        <MoneyText amount={45000.5} type="INCOME" />
        <MoneyText amount={10000} type="TRANSFER" />
        <MoneyText amount={-25000} type="BALANCE" />
      </div>,
    );

    const expense = screen.getByText(/-\$\s?20\.000(?!,\d)/);
    expect(expense).toHaveClass('text-red-700', 'tabular-nums');

    const income = screen.getByText(/\+\$\s?45\.000,50/);
    expect(income).toHaveClass('text-emerald-700', 'tabular-nums');

    const transfer = screen.getByText(/^\$\s?10\.000$/);
    expect(transfer).toHaveClass('text-slate-700', 'tabular-nums');

    const negativeBalance = screen.getByText(/-\$\s?25\.000(?!,\d)/);
    expect(negativeBalance).toHaveClass('text-red-700', 'tabular-nums');
  });
});
