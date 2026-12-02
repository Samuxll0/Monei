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
        <label htmlFor="tag-input" className="block text-sm font-medium text-slate-800">
          {label}
        </label>
        <span className="text-xs text-slate-500">
          {value.length} / {MAX_TAGS_PER_TRANSACTION}
        </span>
      </div>

      {value.length > 0 ? (
        <ul aria-label="Etiquetas seleccionadas" className="flex flex-wrap gap-2">
          {value.map((tag, index) => (
            <li
              key={tag}
              className="inline-flex min-h-11 items-center gap-1.5 rounded-full border border-teal-200 bg-teal-50 pl-3 pr-1.5 text-sm font-medium text-teal-900"
            >
              <span>#{tag}</span>
              <button
                type="button"
                disabled={disabled}
                aria-label={`Quitar etiqueta ${tag}`}
                onClick={() => handleRemove(index)}
                className="inline-flex h-9 w-9 items-center justify-center rounded-full text-teal-800 transition hover:bg-teal-100 focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-teal-700 disabled:opacity-50"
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
            className="min-h-11 min-w-0 flex-1 rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none disabled:bg-slate-100"
          />
          <button
            type="button"
            disabled={disabled || normalizeTagInput(inputValue) === ''}
            onMouseDown={(event) => event.preventDefault()}
            onClick={() => addTags([inputValue])}
            className="inline-flex min-h-11 shrink-0 items-center justify-center rounded-xl border border-teal-700 bg-white px-3.5 text-sm font-semibold text-teal-800 transition hover:bg-teal-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-50"
          >
            Agregar
          </button>
        </div>

        {isFocused && suggestionsQuery.isLoading ? (
          <p className="mt-1.5 text-xs text-slate-500">Buscando etiquetas…</p>
        ) : null}

        {isFocused && suggestions.length > 0 ? (
          <ul
            role="listbox"
            aria-label="Sugerencias de etiquetas"
            className="mt-1.5 max-h-48 overflow-y-auto rounded-xl border border-slate-200 bg-white p-1.5 shadow-md"
          >
            {suggestions.map((suggestion) => (
              <li key={suggestion.id} role="option" aria-selected="false">
                <button
                  type="button"
                  onMouseDown={(event) => event.preventDefault()}
                  onClick={() => addTags([suggestion.name])}
                  className="flex min-h-11 w-full items-center rounded-lg px-3 py-2 text-left text-sm font-medium text-slate-800 transition hover:bg-teal-50 hover:text-teal-900 focus-visible:outline-2 focus-visible:outline-teal-700"
                >
                  #{suggestion.name}
                </button>
              </li>
            ))}
          </ul>
        ) : null}
      </div>

      {displayedError ? (
        <p role="alert" className="text-sm text-red-700">
          {displayedError}
        </p>
      ) : null}
    </div>
  );
}
