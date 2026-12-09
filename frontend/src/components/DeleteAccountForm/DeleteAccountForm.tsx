import { deleteAccount } from '../../api/account';
import { PasswordConfirmForm } from '../PasswordConfirmForm/PasswordConfirmForm';

interface DeleteAccountFormProps {
  /** Resolves once the plan's and logs' edits are saved: `false` when some are still only here. */
  settled: () => Promise<boolean>;
  /** Opens the plan PDF, to keep the plans on paper before they go. */
  onExportPlans: () => void;
  /** The account is locked and every session has ended. */
  onDeleted: () => void;
  onBack: () => void;
}

export function DeleteAccountForm({
  settled,
  onExportPlans,
  onDeleted,
  onBack,
}: DeleteAccountFormProps) {
  const confirm = async (password: string) => {
    // Restoring the account brings back what the server has, so it has to have every edit first.
    if (!(await settled())) {
      return 'Noch nicht alles gespeichert — bitte warten, bis die Verbindung wieder da ist.';
    }
    const result = await deleteAccount(password);
    if (result === 'ok') {
      onDeleted();
      return null;
    }
    if (result === 'wrong-password') return 'Passwort ist falsch.';
    if (result === 'last-admin') {
      return 'Du bist der einzige Admin — mach zuerst jemand anderen zum Admin.';
    }
    return 'Löschen fehlgeschlagen — Backend erreichbar?';
  };

  return (
    <PasswordConfirmForm
      title="Konto löschen"
      description="Alle Pläne, Einträge, Termine, Timer und Fotos werden gelöscht, und du wirst auf allen Geräten abgemeldet. 7 Tage lang kannst du das Konto noch über den Link wiederherstellen, den wir dir per E-Mail schicken."
      keepCopy={{ label: 'Pläne vorher als PDF sichern', onClick: onExportPlans }}
      checkLabel="Ich möchte mein Konto löschen"
      submitLabel="Konto löschen"
      onConfirm={confirm}
      onBack={onBack}
    />
  );
}
