import { useEffect, useRef, useState, type PointerEvent as ReactPointerEvent } from 'react';

/** How long a finger rests on a pill before it lifts, so a swipe across the calendar still scrolls. */
const LONG_PRESS_MS = 400;
/** How far a finger may wander during that wait before the press counts as a scroll instead. */
const TOUCH_SLOP = 8;
/** How far the mouse moves with the button down before a press is a drag rather than a click. */
const MOUSE_SLOP = 4;

/** The pill being dragged: how far it has moved, and the date of the cell it is over. */
export interface SessionDrag {
  id: string;
  dx: number;
  dy: number;
  over: string | null;
}

/** The date of the calendar cell under a point, from the cell's `data-date`. */
function dateAt(x: number, y: number): string | null {
  return document.elementFromPoint(x, y)?.closest<HTMLElement>('[data-date]')?.dataset.date ?? null;
}

/** The click that follows releasing a dragged pill would otherwise open a sheet. */
function swallowNextClick() {
  const swallow = (e: MouseEvent) => {
    e.stopPropagation();
    e.preventDefault();
  };
  window.addEventListener('click', swallow, { capture: true, once: true });
  // No click follows a release outside the pill's cell, so the listener must not outlive this one.
  setTimeout(() => window.removeEventListener('click', swallow, { capture: true }), 0);
}

/**
 * Drags a session pill onto another day. A finger lifts the pill with a long press, since a plain
 * swipe has to keep scrolling the page; a mouse lifts it as soon as it moves with the button down.
 */
export function useSessionDrag(onDrop: (id: string, date: string) => void) {
  const [drag, setDrag] = useState<SessionDrag | null>(null);
  const cancel = useRef<(() => void) | null>(null);

  useEffect(() => () => cancel.current?.(), []);

  const start = (id: string, e: ReactPointerEvent) => {
    if (e.button !== 0) return;
    cancel.current?.();
    const touch = e.pointerType === 'touch';
    const { pointerId, clientX: startX, clientY: startY } = e;
    let lifted = false;
    let over: string | null = null;

    const lift = () => {
      lifted = true;
      setDrag({ id, dx: 0, dy: 0, over: null });
    };
    const timer = touch ? window.setTimeout(lift, LONG_PRESS_MS) : undefined;

    function move(ev: PointerEvent) {
      if (ev.pointerId !== pointerId) return;
      const dx = ev.clientX - startX;
      const dy = ev.clientY - startY;
      if (!lifted) {
        const distance = Math.hypot(dx, dy);
        if (touch) {
          if (distance > TOUCH_SLOP) end();
          return;
        }
        if (distance < MOUSE_SLOP) return;
        lifted = true;
      }
      over = dateAt(ev.clientX, ev.clientY);
      setDrag({ id, dx, dy, over });
    }

    function up(ev: PointerEvent) {
      if (ev.pointerId !== pointerId) return;
      const dropped = lifted;
      end();
      if (!dropped) return;
      swallowNextClick();
      if (over) onDrop(id, over);
    }

    // Once lifted, the finger moves the pill instead of scrolling the page. This has to be a
    // non-passive touch listener: Safari ignores touch-action set after the touch has begun.
    function holdPage(ev: TouchEvent) {
      if (lifted) ev.preventDefault();
    }

    // A long press would otherwise open the browser's menu for the pill.
    function noMenu(ev: Event) {
      ev.preventDefault();
    }

    function end() {
      window.clearTimeout(timer);
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', up);
      window.removeEventListener('pointercancel', end);
      window.removeEventListener('touchmove', holdPage);
      window.removeEventListener('contextmenu', noMenu);
      cancel.current = null;
      setDrag(null);
    }

    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
    window.addEventListener('pointercancel', end);
    window.addEventListener('touchmove', holdPage, { passive: false });
    window.addEventListener('contextmenu', noMenu);
    cancel.current = end;
  };

  return { drag, start };
}
