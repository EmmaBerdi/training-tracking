import { useEffect, useState } from 'react';
import { formatClock } from '../../state/timerOps';
import { cancelCues, loadSoundOn, scheduleCue } from '../../utils/sound';
import styles from './RestTimer.module.scss';

interface RestTimerProps {
  seconds: number;
  onClose: () => void;
}

/** How long "Weiter" stays up after the rest, so its beep isn't cut off by the bar closing. */
const DONE_MS = 1500;

/**
 * The pause after a set, or a round of a superset or circuit, as a bar over the footer: the workout
 * stays in view and can still be logged while it counts down. Remount it to start over.
 */
export function RestTimer({ seconds, onClose }: RestTimerProps) {
  const [endsAt] = useState(() => Date.now() + seconds * 1000);
  const [now, setNow] = useState(() => Date.now());
  const left = Math.max(0, Math.ceil((endsAt - now) / 1000));

  // Scheduled on the audio clock up front, so the beeps land on time in a throttled tab.
  useEffect(() => {
    if (!loadSoundOn()) return;
    for (let s = 3; s >= 1; s--) {
      if (seconds > s) scheduleCue('tick', seconds - s);
    }
    scheduleCue('work', seconds);
    return cancelCues;
  }, [seconds]);

  useEffect(() => {
    const tick = window.setInterval(() => setNow(Date.now()), 250);
    return () => window.clearInterval(tick);
  }, []);

  useEffect(() => {
    if (left > 0) return;
    const close = window.setTimeout(onClose, DONE_MS);
    return () => window.clearTimeout(close);
  }, [left, onClose]);

  return (
    <div className={styles.rest} data-done={left === 0} role="status">
      <span className={styles.label}>{left > 0 ? 'Pause' : 'Weiter'}</span>
      <span className={styles.count}>{formatClock(left)}</span>
      <button type="button" className={styles.skip} onClick={onClose}>
        {left > 0 ? 'Überspringen' : 'OK'}
      </button>
    </div>
  );
}
