import type { ToastMessage } from '../../hooks/useToast';
import styles from './Toast.module.scss';

export function Toast({ message }: { message: ToastMessage | null }) {
  return (
    <div
      className={`${styles.toast} ${message ? styles.on : ''} ${
        message?.celebrate ? styles.celebrate : ''
      }`}
    >
      {message?.celebrate && <span aria-hidden="true">🏆 </span>}
      {message?.text}
    </div>
  );
}
