import { resetAccountData } from '../../api/account';
import { PasswordConfirmForm } from '../PasswordConfirmForm/PasswordConfirmForm';

interface ResetDataFormProps {
  /** Resolves once the plan's and logs' edits are saved: `false` when some are still only here. */
  settled: () => Promise<boolean>;
  /** Opens the data export, to keep a copy before everything goes. */
  onExportData: () => void;
  /** Everything is gone on the server; the device still shows the old data. */
  onReset: () => void;
  onBack: () => void;
}

/** Starting over: the account stays, everything trained with it goes. */
export function ResetDataForm({ settled, onExportData, onReset, onBack }: ResetDataFormProps) {
  const confirm = async (password: string) => {
    // An edit still on its way would otherwise land after the wipe and bring part of it back.
    if (!(await settled())) {
      return 'Noch nicht alles gespeichert — bitte warten, bis die Verbindung wieder da ist.';
    }
    const result = await resetAccountData(password);
    if (result === 'ok') {
      onReset();
      return null;
    }
    if (result === 'wrong-password') return 'Passwort ist falsch.';
    return 'Löschen fehlgeschlagen — Backend erreichbar?';
  };

  return (
    <PasswordConfirmForm
      title="Alle Daten löschen"
      description="Alle Pläne, Einträge, Termine und Serien, Timer, eigenen Aktivitäten und Blockarten, deine Bibliothek und alle Fotos werden sofort und endgültig gelöscht. Dein Konto bleibt, du bleibst angemeldet, und ein abonnierter Kalender ist danach leer."
      keepCopy={{ label: 'Daten vorher exportieren', onClick: onExportData }}
      checkLabel="Ich möchte alle meine Daten löschen"
      submitLabel="Alles löschen"
      onConfirm={confirm}
      onBack={onBack}
    />
  );
}
