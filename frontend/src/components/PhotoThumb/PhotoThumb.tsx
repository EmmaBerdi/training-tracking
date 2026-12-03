import { useExerciseImage } from '../../hooks/useExerciseImage';
import styles from './PhotoThumb.module.scss';

interface PhotoThumbProps {
  imageId: string;
  onRemove: () => void;
}

/** One attached photo with its remove button; its own component so each loads its own picture. */
export function PhotoThumb({ imageId, onRemove }: PhotoThumbProps) {
  const preview = useExerciseImage(imageId);
  return (
    <div className={styles.thumb}>
      {preview ? (
        <img className={styles.preview} src={preview} alt="" />
      ) : (
        <span className={styles.preview} />
      )}
      <button
        type="button"
        className={styles.remove}
        aria-label="Bild entfernen"
        onClick={onRemove}
      >
        ×
      </button>
    </div>
  );
}
