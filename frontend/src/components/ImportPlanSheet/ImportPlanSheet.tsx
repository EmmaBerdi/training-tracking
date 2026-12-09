import { useState, type DragEvent } from 'react';
import type { BlockKind, BlockKindInput, SessionType } from '../../types';
import type { SaveBlockKindResult } from '../../api/blockKinds';
import {
  importedOwnKinds,
  importedTypeLabels,
  kindLabelKey,
  matchBlockKind,
  matchSessionType,
  parsePlanImport,
  type ImportedPlan,
} from '../../state/planImport';
import { defaultSessionTypeColor, sessionTypeAccent } from '../../utils/cssVar';
import styles from './ImportPlanSheet.module.scss';

interface ImportPlanSheetProps {
  types: SessionType[];
  onAddType: (input: { label: string; color?: string }) => Promise<SessionType | null>;
  /** The shared kinds and the account's own, which the file's own kinds are matched against. */
  kinds: BlockKind[];
  onAddKind: (input: BlockKindInput) => Promise<SaveBlockKindResult>;
  /**
   * `typeFor` maps each activity label of the file ('' = none given) to the chosen session type,
   * `kindFor` each own kind's {@link kindLabelKey} to the account's kind. Maps, as the labels are
   * the file's text: on an object, "constructor" would find a value.
   */
  onImport: (
    plan: ImportedPlan,
    typeFor: Map<string, string>,
    kindFor: Map<string, BlockKind>,
  ) => void;
}

export function ImportPlanSheet({
  types,
  onAddType,
  kinds,
  onAddKind,
  onImport,
}: ImportPlanSheetProps) {
  const [text, setText] = useState('');
  const [errors, setErrors] = useState<string[]>([]);
  const [plan, setPlan] = useState<ImportedPlan | null>(null);
  const [typeFor, setTypeFor] = useState<Map<string, string>>(new Map());
  const [creating, setCreating] = useState(false);
  const [dragging, setDragging] = useState(false);
  const [importing, setImporting] = useState(false);
  const [kindError, setKindError] = useState<string | null>(null);

  const labels = plan ? importedTypeLabels(plan) : [];
  const complete = labels.every((l) => typeFor.has(l));
  const ownKinds = plan ? importedOwnKinds(plan) : [];
  const newKinds = ownKinds.filter((k) => !matchBlockKind(k.label, kinds));

  /** The file's own kinds the account lacks are created first, so every block has one to point at. */
  const handleImport = async (imported: ImportedPlan) => {
    setKindError(null);
    setImporting(true);
    const kindFor = new Map<string, BlockKind>();
    for (const input of ownKinds) {
      const result = matchBlockKind(input.label, kinds) ?? (await onAddKind(input));
      if (typeof result === 'string') {
        setImporting(false);
        setKindError(
          result === 'full'
            ? `Blockart „${input.label}“ hat keinen Platz mehr — lösche zuerst eine eigene.`
            : `Blockart „${input.label}“ konnte nicht angelegt werden.`,
        );
        return;
      }
      kindFor.set(kindLabelKey(input.label), result);
    }
    onImport(imported, typeFor, kindFor);
  };

  const handleCheck = (source: string) => {
    const result = parsePlanImport(source);
    if (!result.ok) {
      setErrors(result.errors);
      return;
    }
    setErrors([]);
    setPlan(result.plan);
    // Only exact label matches are preselected; anything else is left for the user to decide.
    const matched = new Map<string, string>();
    for (const label of importedTypeLabels(result.plan)) {
      const type = matchSessionType(label, types);
      if (type) matched.set(label, type.id);
    }
    setTypeFor(matched);
  };

  /** A dropped or picked file is checked straight away: choosing it is the whole gesture. */
  const loadFile = async (file: File) => {
    const content = await file.text();
    setText(content);
    handleCheck(content);
  };

  const handleDrop = (e: DragEvent<HTMLTextAreaElement>) => {
    setDragging(false);
    const file = e.dataTransfer.files[0];
    // Dragged text is left to the textarea's own drop handling.
    if (!file) return;
    e.preventDefault();
    void loadFile(file);
  };

  const pickFile = async (input: HTMLInputElement) => {
    const file = input.files?.[0];
    if (!file) return;
    await loadFile(file);
    // Cleared so picking the same file again after fixing it still counts as a change.
    input.value = '';
  };

  const handleCreateType = async (label: string) => {
    setCreating(true);
    const created = await onAddType({ label, color: defaultSessionTypeColor() });
    setCreating(false);
    if (created) setTypeFor((prev) => new Map(prev).set(label, created.id));
  };

  if (!plan) {
    return (
      <>
        <h2 className={styles.title}>Plan importieren</h2>
        <div className={styles.sub}>
          JSON-Datei wählen, ins Feld ziehen oder den Inhalt einfügen. Die Pläne werden zu den
          bestehenden hinzugefügt. Die Anleitung beschreibt das Format und lässt sich samt
          Wunschplan einer KI geben.
        </div>

        <div className={styles.downloads}>
          <a
            className={styles.download}
            href={`${import.meta.env.BASE_URL}plan-import.md`}
            download="Plan-Import-Anleitung.md"
          >
            Anleitung (.md)
          </a>
          <a
            className={styles.download}
            href={`${import.meta.env.BASE_URL}plan-import-example.json`}
            download="Plan-Import-Beispiel.json"
          >
            Beispiel (.json)
          </a>
        </div>

        <div className={styles.field}>
          <label htmlFor="import-file">Datei</label>
          <input
            id="import-file"
            type="file"
            accept=".json,application/json"
            onChange={(e) => void pickFile(e.currentTarget)}
          />
        </div>

        <div className={styles.field}>
          <label htmlFor="import-json">JSON</label>
          <textarea
            id="import-json"
            className={`${styles.json} ${dragging ? styles.dragging : ''}`}
            value={text}
            onChange={(e) => setText(e.target.value)}
            onDragOver={(e) => {
              e.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={handleDrop}
            placeholder="JSON-Datei hierher ziehen oder Inhalt einfügen"
            spellCheck={false}
            rows={10}
          />
        </div>

        {errors.length > 0 && (
          <ul className={styles.error}>
            {errors.map((e, i) => (
              <li key={i}>{e}</li>
            ))}
          </ul>
        )}

        <button
          type="button"
          className={styles.solid}
          onClick={() => handleCheck(text)}
          disabled={!text.trim()}
        >
          Prüfen
        </button>
      </>
    );
  }

  return (
    <>
      <h2 className={styles.title}>Plan importieren</h2>
      <div className={styles.sub}>
        {plan.days.length === 1 ? '1 Plan' : `${plan.days.length} Pläne`}
        {plan.warmup.length > 0 && `, ${plan.warmup.length} Aufwärmpunkte`} gefunden.
      </div>

      <ul className={styles.days}>
        {plan.days.map((d, i) => (
          <li key={i}>
            <strong>{d.short}</strong> · {d.title}
            <span className={styles.count}>
              {d.blocks.reduce((n, b) => n + b.ex.length, 0)} Übungen
            </span>
          </li>
        ))}
      </ul>

      {labels.map((label) => (
        <div key={label} className={styles.field}>
          <label>{label ? `Aktivität für „${label}“` : 'Aktivität (nicht angegeben)'}</label>
          <div className={styles.chips}>
            {types.map((t) => (
              <button
                key={t.id}
                type="button"
                className={`${styles.chip} ${t.id === typeFor.get(label) ? styles.chipOn : ''}`}
                style={sessionTypeAccent(t)}
                aria-pressed={t.id === typeFor.get(label)}
                onClick={() => setTypeFor((prev) => new Map(prev).set(label, t.id))}
              >
                {t.label}
              </button>
            ))}
            {label && !matchSessionType(label, types) && (
              <button
                type="button"
                className={styles.chip}
                disabled={creating}
                onClick={() => void handleCreateType(label)}
              >
                + „{label}“ anlegen
              </button>
            )}
          </div>
        </div>
      ))}

      {newKinds.length > 0 && (
        <div className={styles.hint}>
          {newKinds.length === 1 ? 'Neue Blockart' : 'Neue Blockarten'}:{' '}
          {newKinds.map((k) => k.label).join(', ')} — wird beim Import angelegt.
        </div>
      )}
      {kindError && <div className={styles.kindError}>{kindError}</div>}

      <button
        type="button"
        className={styles.solid}
        onClick={() => void handleImport(plan)}
        disabled={!complete || importing}
      >
        {plan.days.length === 1 ? 'Plan importieren' : `${plan.days.length} Pläne importieren`}
      </button>
      <button type="button" className={styles.ghost} onClick={() => setPlan(null)}>
        Zurück zum JSON
      </button>
    </>
  );
}
