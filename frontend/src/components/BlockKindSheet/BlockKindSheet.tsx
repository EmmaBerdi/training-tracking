import { useState } from 'react';
import type { BlockKind, BlockKindInput } from '../../types';
import type { SaveBlockKindResult } from '../../api/blockKinds';
import { BLOCK_KIND_COLORS, MAX_LEN } from '../../data/constants';
import type { KindUse } from '../../state/blockKinds';
import { colorAccent } from '../../utils/cssVar';
import styles from './BlockKindSheet.module.scss';

interface BlockKindSheetProps {
  kinds: BlockKind[];
  /** The block's kind now; undefined while the kinds load. */
  current: BlockKind | undefined;
  blockName: string;
  onPick: (kind: BlockKind) => void;
  /** Creates an own kind, or with `id` renames and recolours one. */
  onSave: (input: BlockKindInput, id?: string) => Promise<SaveBlockKindResult>;
  onDelete: (id: string) => Promise<'ok' | 'in-use' | 'failed'>;
  /** The blocks of the kind, as the plans are shown and as they are saved. */
  usesOf: (kind: BlockKind) => KindUse[];
  onClose: () => void;
}

/** A new own kind starts out in the first colour no kind has yet. */
function freshColor(kinds: BlockKind[]): string {
  const taken = new Set(kinds.map((k) => k.color.toLowerCase()));
  return BLOCK_KIND_COLORS.find((c) => !taken.has(c)) ?? BLOCK_KIND_COLORS[0];
}

/**
 * Picks the block's kind; the user's own kinds are created, renamed, recoloured and deleted here
 * too, where they are used. Those changes are saved at once, not with the plan.
 */
export function BlockKindSheet({
  kinds,
  current,
  blockName,
  onPick,
  onSave,
  onDelete,
  usesOf,
  onClose,
}: BlockKindSheetProps) {
  const [editing, setEditing] = useState<BlockKind | 'new' | null>(null);

  if (editing) {
    return (
      <KindForm
        key={editing === 'new' ? 'new' : editing.id}
        kind={editing === 'new' ? null : editing}
        initialColor={editing === 'new' ? freshColor(kinds) : editing.color}
        onSave={async (input) => {
          const result = await onSave(input, editing === 'new' ? undefined : editing.id);
          if (typeof result === 'string') return result;
          if (editing === 'new') onPick(result);
          setEditing(null);
          return result;
        }}
        onDelete={async (kind) => {
          const result = await onDelete(kind.id);
          if (result === 'ok') setEditing(null);
          return result;
        }}
        usesOf={usesOf}
        onBack={() => setEditing(null)}
      />
    );
  }

  const shared = kinds.filter((k) => !k.custom);
  const own = kinds.filter((k) => k.custom);
  const chip = (kind: BlockKind) => (
    <button
      key={kind.id}
      type="button"
      className={`${styles.chip} ${kind.id === current?.id ? styles.chipOn : ''}`}
      style={colorAccent(kind.color)}
      aria-pressed={kind.id === current?.id}
      onClick={() => onPick(kind)}
    >
      {kind.id !== current?.id && <span className={styles.dot} aria-hidden="true" />}
      {kind.label}
    </button>
  );

  return (
    <>
      <h2 className={styles.title}>Blockart</h2>
      <div className={styles.sub}>Für den Block „{blockName || 'Ohne Namen'}“.</div>

      <h3 className={styles.overline}>Standard</h3>
      <div className={styles.chips}>{shared.map(chip)}</div>

      <h3 className={styles.overline}>Eigene</h3>
      <div className={styles.chips}>
        {own.map(chip)}
        <button
          type="button"
          className={`${styles.chip} ${styles.chipAdd}`}
          onClick={() => setEditing('new')}
        >
          + Neu
        </button>
      </div>
      {current?.custom && (
        <button type="button" className={styles.editLink} onClick={() => setEditing(current)}>
          „{current.label}“ bearbeiten ›
        </button>
      )}

      <button type="button" className={styles.ghost} onClick={onClose}>
        Fertig
      </button>
    </>
  );
}

interface KindFormProps {
  /** Null for a new kind. */
  kind: BlockKind | null;
  initialColor: string;
  onSave: (input: BlockKindInput) => Promise<SaveBlockKindResult>;
  onDelete: (kind: BlockKind) => Promise<'ok' | 'in-use' | 'failed'>;
  usesOf: (kind: BlockKind) => KindUse[];
  onBack: () => void;
}

function KindForm({ kind, initialColor, onSave, onDelete, usesOf, onBack }: KindFormProps) {
  const [label, setLabel] = useState(kind?.label ?? '');
  const [color, setColor] = useState(initialColor);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  /** Why the kind can't go: the blocks that use it, or none known here but the server's. */
  const [inUse, setInUse] = useState<KindUse[] | null>(null);

  const ownColor = !BLOCK_KIND_COLORS.includes(color.toLowerCase());

  const save = async () => {
    setError(null);
    setBusy(true);
    const result = await onSave({ label: label.trim(), color });
    setBusy(false);
    if (result === 'label-taken') setError('Diese Blockart gibt es schon.');
    else if (result === 'full') setError('Mehr eigene Blockarten gehen nicht — lösche erst eine.');
  };

  const remove = async () => {
    if (!kind) return;
    setError(null);
    // The plan being edited may use the kind without the server knowing yet, so look here first.
    const uses = usesOf(kind);
    if (uses.length) {
      setInUse(uses);
      return;
    }
    if (!window.confirm(`Blockart „${kind.label}“ löschen?`)) return;
    setBusy(true);
    const result = await onDelete(kind);
    setBusy(false);
    if (result === 'in-use') setInUse([]);
  };

  return (
    <>
      <h2 className={styles.title}>{kind ? 'Blockart bearbeiten' : 'Neue Blockart'}</h2>
      <div className={styles.sub}>
        {kind
          ? 'Gilt sofort für alle Pläne mit dieser Art.'
          : 'Steht danach in allen Plänen zur Wahl.'}
      </div>

      <div className={styles.field}>
        <label htmlFor="kind-label">Bezeichnung</label>
        <input
          id="kind-label"
          maxLength={MAX_LEN.blockKindLabel}
          value={label}
          onChange={(e) => setLabel(e.target.value)}
          placeholder="z. B. Mobility"
        />
      </div>

      <div className={styles.field}>
        <span className={styles.fieldLabel}>Farbe</span>
        <div className={styles.swatches}>
          {BLOCK_KIND_COLORS.map((c) => (
            <button
              key={c}
              type="button"
              className={`${styles.swatch} ${c === color.toLowerCase() ? styles.swatchOn : ''}`}
              style={colorAccent(c)}
              aria-label={`Farbe ${c}`}
              aria-pressed={c === color.toLowerCase()}
              onClick={() => setColor(c)}
            />
          ))}
          <label
            className={`${styles.swatch} ${styles.swatchOwn} ${ownColor ? styles.swatchOn : ''}`}
            style={ownColor ? colorAccent(color) : undefined}
          >
            <input type="color" value={color} onChange={(e) => setColor(e.target.value)} />
            {!ownColor && 'Eigene'}
          </label>
        </div>
      </div>

      <div className={styles.preview} style={colorAccent(color)}>
        <span className={styles.bar} aria-hidden="true" />
        {label.trim() || 'Vorschau'}
      </div>

      {inUse && (
        <div className={styles.inUse} role="alert">
          <div className={styles.inUseTitle}>„{kind?.label}“ wird noch benutzt</div>
          {inUse.length ? (
            <>
              <div>Gib diesen Blöcken zuerst eine andere Art:</div>
              <ul className={styles.uses}>
                {inUse.map((use, i) => (
                  <li key={i}>
                    <span>{use.plan}</span>
                    <span className={styles.useBlock}>Block „{use.block}“</span>
                  </li>
                ))}
              </ul>
            </>
          ) : (
            <div>In einem gespeicherten Plan — speichere erst deine Änderungen.</div>
          )}
        </div>
      )}
      {error && <div className={styles.error}>{error}</div>}

      <button
        type="button"
        className={styles.solid}
        disabled={busy || !label.trim()}
        onClick={save}
      >
        {kind ? 'Speichern' : 'Anlegen'}
      </button>
      {kind && (
        <button type="button" className={styles.dangerLink} disabled={busy} onClick={remove}>
          „{kind.label}“ löschen
        </button>
      )}
      <button type="button" className={styles.ghost} onClick={onBack}>
        Zurück
      </button>
    </>
  );
}
