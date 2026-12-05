import { useQuery } from '@tanstack/react-query';
import { useState, type ChangeEvent, type KeyboardEvent } from 'react';
import {
  listTags,
  MAX_TAG_LENGTH,
  MAX_TAGS_PER_TRANSACTION,
  normalizeTagInput,
  tagComparisonKey,
  TAGS_QUERY_KEY,
} from './tagsApi';

interface TagInputProps {
  value: readonly string[];
  onChange: (tags: string[]) => void;
  label?: string;
  placeholder?: string;
  error?: string;
  disabled?: boolean;
}

export function TagInput({
  value,
  onChange,
  label = 'Etiquetas',
  placeholder = 'Ej. viaje, cumpleaños (Enter o coma)',
  error,
  disabled = false,
}: TagInputProps) {
  const [inputValue, setInputValue] = useState('');
  const [isFocused, setIsFocused] = useState(false);
  const [localError, setLocalError] = useState<string | null>(null);

  const normalizedQuery = normalizeTagInput(inputValue);

  const suggestionsQuery = useQuery({
    queryKey: [...TAGS_QUERY_KEY, normalizedQuery],
    queryFn: () => listTags(normalizedQuery || undefined),
    enabled: !disabled && isFocused,
  });

  const selectedKeys = new Set(value.map((tag) => tagComparisonKey(tag)));
  const suggestions = (suggestionsQuery.data ?? []).filter(
    (tag) => !selectedKeys.has(tagComparisonKey(tag.name)),
  );

  const addTags = (candidates: readonly string[]) => {
    const nextTags = [...value];
    const keys = new Set(nextTags.map((tag) => tagComparisonKey(tag)));

    for (const candidate of candidates) {
      const normalized = normalizeTagInput(candidate);
      if (!normalized) {
        continue;
      }
      if (normalized.length > MAX_TAG_LENGTH) {
        setLocalError(`Cada etiqueta puede tener máximo ${MAX_TAG_LENGTH} caracteres.`);
        return;
      }
      const key = tagComparisonKey(normalized);
      if (keys.has(key)) {
        continue;
      }
      if (nextTags.length >= MAX_TAGS_PER_TRANSACTION) {
        setLocalError(`Puedes agregar máximo ${MAX_TAGS_PER_TRANSACTION} etiquetas.`);
        return;
      }
      keys.add(key);
      nextTags.push(normalized);
    }

    setLocalError(null);
    if (nextTags.length !== value.length) {
      onChange(nextTags);
    }
    setInputValue('');
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter' || event.key === ',') {
      event.preventDefault();
      addTags([inputValue]);
    }
  };

  const handleChange = (event: ChangeEvent<HTMLInputElement>) => {
    const nextValue = event.target.value;
    setLocalError(null);
    if (nextValue.includes(',')) {
      const parts = nextValue.split(',');
      const trailing = parts.pop() ?? '';
      addTags(parts);
      setInputValue(trailing);
      return;
    }
    setInputValue(nextValue);
  };

  const handleRemove = (indexToRemove: number) => {
    setLocalError(null);
    onChange(value.filter((_, index) => index !== indexToRemove));
  };

  const displayedError = localError ?? error ?? null;

  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between gap-2">
        <label htmlFor="tag-input" className="block text-sm font-medium text-monei-text">
          {label}
        </label>
        <span className="text-xs text-monei-muted">
          {value.length} / {MAX_TAGS_PER_TRANSACTION}
        </span>
      </div>

      {value.length > 0 ? (
        <ul aria-label="Etiquetas seleccionadas" className="flex flex-wrap gap-2">
          {value.map((tag, index) => (
            <li
              key={tag}
              className="inline-flex min-h-11 items-center gap-1.5 rounded-full border border-monei-lime/30 bg-monei-forest/60 pl-3.5 pr-1.5 text-sm font-medium text-monei-lime"
            >
              <span>#{tag}</span>
              <button
                type="button"
                disabled={disabled}
                aria-label={`Quitar etiqueta ${tag}`}
                onClick={() => handleRemove(index)}
                className="inline-flex h-9 w-9 items-center justify-center rounded-full text-monei-lime transition hover:bg-monei-lime/15 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-monei-lime disabled:opacity-50"
              >
                ×
              </button>
            </li>
          ))}
        </ul>
      ) : null}

      <div className="relative">
        <div className="flex gap-2">
          <input
            id="tag-input"
            type="text"
            value={inputValue}
            disabled={disabled}
            placeholder={placeholder}
            aria-invalid={displayedError ? 'true' : 'false'}
            aria-autocomplete="list"
            aria-expanded={isFocused && suggestions.length > 0}
            onFocus={() => setIsFocused(true)}
            onBlur={() => setIsFocused(false)}
            onKeyDown={handleKeyDown}
            onChange={handleChange}
            className="monei-input min-w-0 flex-1 px-4 py-2.5 text-base"
          />
          <button
            type="button"
            disabled={disabled || normalizeTagInput(inputValue) === ''}
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => addTags([inputValue])}
            className="monei-btn-secondary shrink-0 border-monei-lime/35 px-4 text-sm text-monei-lime hover:bg-monei-lime/10"
          >
            Agregar
          </button>
        </div>

        {isFocused && suggestionsQuery.isLoading ? (
          <p className="mt-1.5 text-xs text-monei-muted">Buscando etiquetas…</p>
        ) : null}

        {isFocused && suggestions.length > 0 ? (
          <ul
            role="listbox"
            aria-label="Sugerencias de etiquetas"
            className="monei-card-elevated mt-1.5 max-h-48 overflow-y-auto rounded-2xl p-1.5"
          >
            {suggestions.map((suggestion) => (
              <li key={suggestion.id} role="option" aria-selected="false">
                <button
                  type="button"
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => addTags([suggestion.name])}
                  className="flex min-h-11 w-full items-center rounded-xl px-3 py-2 text-left text-sm font-medium text-monei-text transition hover:bg-monei-forest/60 hover:text-monei-lime focus-visible:outline-2 focus-visible:outline-monei-lime"
                >
                  #{suggestion.name}
                </button>
              </li>
            ))}
          </ul>
        ) : null}
      </div>

      {displayedError ? (
        <p role="alert" className="text-sm text-monei-expense">
          {displayedError}
        </p>
      ) : null}
    </div>
  );
}
