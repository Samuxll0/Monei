import { describe, expect, it } from 'vitest';
import {
  MAX_MONEY_EXCLUSIVE_INTEGER_DIGITS,
  formatMoney,
  formatNormalizedMoneyForInput,
  formatThousandsSpanish,
  parseMoneyInput,
} from './formatMoney';

function normalizeNbsp(text: string): string {
  return text.replace(/\u00a0/g, ' ');
}

describe('formatMoney', () => {
  it('formatea COP enteros sin decimales con separador de miles', () => {
    expect(normalizeNbsp(formatMoney(20000, 'COP'))).toBe('$ 20.000');
    expect(normalizeNbsp(formatMoney(0, 'COP'))).toBe('$ 0');
    expect(normalizeNbsp(formatMoney(-25000, 'COP'))).toBe('-$ 25.000');
  });

  it('muestra dos decimales exactos en COP cuando existen centavos distintos de cero', () => {
    expect(normalizeNbsp(formatMoney(20000.5, 'COP'))).toBe('$ 20.000,50');
    expect(normalizeNbsp(formatMoney('0.30', 'COP'))).toBe('$ 0,30');
    expect(normalizeNbsp(formatMoney('20000.00', 'COP'))).toBe('$ 20.000');
  });

  it('mantiene dos decimales en monedas USD y EUR y soporta montos de hasta 12 digitos enteros', () => {
    expect(normalizeNbsp(formatMoney(1234.5, 'USD', 'es-CO'))).toMatch(/1\.234,50/);
    expect(normalizeNbsp(formatMoney(1234.5, 'USD', 'en-US'))).toBe('$1,234.50');
    expect(normalizeNbsp(formatMoney(1234.5, 'EUR', 'es-ES'))).toBe('1234,50 €');
    expect(MAX_MONEY_EXCLUSIVE_INTEGER_DIGITS).toBe(12);
    expect(normalizeNbsp(formatMoney('999999999999.99', 'COP'))).toBe('$ 999.999.999.999,99');
  });
});

describe('parseMoneyInput y formatNormalizedMoneyForInput', () => {
  it('formatea enteros y decimales colombianos mientras normaliza al formato de punto decimal', () => {
    expect(formatThousandsSpanish('20000')).toBe('20.000');
    expect(formatNormalizedMoneyForInput('15000')).toBe('15.000');
    expect(formatNormalizedMoneyForInput('20000.50')).toBe('20.000,50');
    expect(parseMoneyInput('20000')).toEqual({ display: '20.000', normalized: '20000' });
    expect(parseMoneyInput('20000,50')).toEqual({
      display: '20.000,50',
      normalized: '20000.50',
    });
    expect(parseMoneyInput('$ 20.000,50')).toEqual({
      display: '20.000,50',
      normalized: '20000.50',
    });
  });

  it('conserva entradas invalidas sin redondear ni transformar silenciosamente', () => {
    expect(parseMoneyInput('abc')).toEqual({ display: 'abc', normalized: 'abc' });
    expect(parseMoneyInput('-50')).toEqual({ display: '-50', normalized: '-50' });
    expect(parseMoneyInput('1e5')).toEqual({ display: '1e5', normalized: '1e5' });
    expect(parseMoneyInput('10,123')).toEqual({ display: '10,123', normalized: '10.123' });
  });
});
