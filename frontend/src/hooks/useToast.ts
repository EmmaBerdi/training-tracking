import { useCallback, useEffect, useRef, useState } from 'react';

const VISIBLE_MS = 1700;
/** A record stays up longer: mid-workout it is often read only after the bar is put down. */
const CELEBRATE_MS = 2600;

export interface ToastMessage {
  text: string;
  celebrate: boolean;
}

export function useToast() {
  const [message, setMessage] = useState<ToastMessage | null>(null);
  const timer = useRef<number | undefined>(undefined);

  const display = useCallback((next: ToastMessage) => {
    setMessage(next);
    window.clearTimeout(timer.current);
    timer.current = window.setTimeout(
      () => setMessage(null),
      next.celebrate ? CELEBRATE_MS : VISIBLE_MS,
    );
  }, []);

  const show = useCallback((text: string) => display({ text, celebrate: false }), [display]);
  const celebrate = useCallback((text: string) => display({ text, celebrate: true }), [display]);

  useEffect(() => () => window.clearTimeout(timer.current), []);

  return { message, show, celebrate };
}
