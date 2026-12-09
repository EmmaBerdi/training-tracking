import styles from './EditBar.module.scss';

interface EditBarProps {
  onCancel: () => void;
  onSave: () => void;
}

/** Floats over the plan being edited, so ending the edit is at hand wherever it is scrolled. */
export function EditBar({ onCancel, onSave }: EditBarProps) {
  return (
    <div className={styles.bar}>
      <button type="button" className={styles.cancel} onClick={onCancel}>
        Abbrechen
      </button>
      <button type="button" className={styles.save} onClick={onSave}>
        Speichern
      </button>
    </div>
  );
}
