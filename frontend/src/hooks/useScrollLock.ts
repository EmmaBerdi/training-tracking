import { useEffect } from 'react';

/** How many overlays currently hold the lock, so closing one never frees the page under another. */
let holders = 0;
/** Where the page stood when the first overlay opened. */
let savedY = 0;

/**
 * Freezes the page behind a full-screen overlay while it is mounted. On touch screens a swipe that
 * runs past the end of the overlay's own content otherwise scrolls the page underneath it.
 *
 * iOS still scrolls the page when an input in the overlay gets focus, to make room for the
 * keyboard, so the position is put back once the last overlay closes: logging a set would
 * otherwise leave the page somewhere away from the exercise just logged.
 */
export function useScrollLock() {
  useEffect(() => {
    const root = document.documentElement;
    if (holders++ === 0) {
      savedY = window.scrollY;
      root.style.overflow = 'hidden';
    }
    return () => {
      if (--holders === 0) {
        root.style.overflow = '';
        window.scrollTo(0, savedY);
      }
    };
  }, []);
}
