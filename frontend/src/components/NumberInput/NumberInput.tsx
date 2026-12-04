import { useState, type InputHTMLAttributes } from 'react';

interface NumberInputProps extends Omit<
  InputHTMLAttributes<HTMLInputElement>,
  'type' | 'value' | 'onChange'
> {
  value: number;
  onChange: (value: number) => void;
}

/**
 * A number field that can be emptied while typing. Bound straight to a number, a cleared
 * field would snap back to the caller's fallback (0, 1, …) and the next digit typed would
 * land after it, so "60" became "160". The typed text is kept until the field loses focus,
 * and only a non-empty entry reaches the caller; leaving it empty shows the stored value again.
 */
export function NumberInput({ value, onChange, onBlur, ...rest }: NumberInputProps) {
  const [draft, setDraft] = useState<string | null>(null);
  return (
    <input
      {...rest}
      type="number"
      value={draft ?? value}
      onChange={(e) => {
        const text = e.target.value;
        setDraft(text);
        if (text.trim() !== '') onChange(Number(text));
      }}
      onBlur={(e) => {
        setDraft(null);
        onBlur?.(e);
      }}
    />
  );
}
