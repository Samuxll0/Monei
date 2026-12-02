import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { type CategoryItem } from './categoriesApi';
import { CategorySelector } from './CategorySelector';

const CATEGORIES_FIXTURE: CategoryItem[] = [
  {
    id: 1,
    name: 'Comida',
    type: 'EXPENSE',
    color: '#F97316',
    icon: 'utensils',
    parentId: null,
    isDefault: false,
    transactionCount: 0,
    children: [
      {
        id: 101,
        name: 'Mercado',
        type: 'EXPENSE',
        color: '#D97706',
        icon: 'shopping-bag',
        parentId: 1,
        isDefault: false,
        transactionCount: 0,
        children: [],
      },
      {
        id: 102,
        name: 'Restaurantes',
        type: 'EXPENSE',
        color: '#F97316',
        icon: 'utensils',
        parentId: 1,
        isDefault: false,
        transactionCount: 0,
        children: [],
      },
    ],
  },
  {
    id: 2,
    name: 'Transporte',
    type: 'EXPENSE',
    color: '#3B82F6',
    icon: 'car',
    parentId: null,
    isDefault: false,
    transactionCount: 0,
    children: [],
  },
];

function SelectorHarness() {
  const [selectedId, setSelectedId] = useState<number | null>(null);
  return (
    <div>
      <CategorySelector
        categories={CATEGORIES_FIXTURE}
        selectedCategoryId={selectedId}
        onChange={setSelectedId}
      />
      <p data-testid="selected-id">{selectedId ?? 'none'}</p>
    </div>
  );
}

describe('CategorySelector (HU-4.3)', () => {
  it('muestra subcategorías según la categoría elegida y emite la más específica', async () => {
    const user = userEvent.setup();
    render(<SelectorHarness />);

    const categorySelect = screen.getByLabelText('Categoría');
    expect(screen.queryByLabelText('Subcategoría (opcional)')).not.toBeInTheDocument();

    await user.selectOptions(categorySelect, '1');
    expect(screen.getByTestId('selected-id')).toHaveTextContent('1');

    const subcategorySelect = screen.getByLabelText('Subcategoría (opcional)');
    expect(within(subcategorySelect).getByRole('option', { name: 'Mercado' })).toBeInTheDocument();
    expect(
      within(subcategorySelect).getByRole('option', { name: 'Restaurantes' }),
    ).toBeInTheDocument();

    await user.selectOptions(subcategorySelect, '101');
    expect(screen.getByTestId('selected-id')).toHaveTextContent('101');

    await user.selectOptions(subcategorySelect, '');
    expect(screen.getByTestId('selected-id')).toHaveTextContent('1');

    await user.selectOptions(categorySelect, '2');
    expect(screen.getByTestId('selected-id')).toHaveTextContent('2');
    expect(screen.queryByLabelText('Subcategoría (opcional)')).not.toBeInTheDocument();
  });
});
