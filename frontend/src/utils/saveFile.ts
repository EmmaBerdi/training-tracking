export const SAVE_RESULT = {
  saved: 'saved',
  /** The user closed the share sheet. */
  cancelled: 'cancelled',
  /**
   * The share sheet only opens straight from a tap, and the file took too long to arrive for the
   * tap that asked for it to still count: the user has to tap once more.
   */
  needsTap: 'needs-tap',
} as const;

export type SaveResult = (typeof SAVE_RESULT)[keyof typeof SAVE_RESULT];

/**
 * Hands a file to the user. The share sheet where the device has one for files, since an installed
 * iOS app ignores `<a download>`; elsewhere a plain download.
 */
export async function saveFile(file: File): Promise<SaveResult> {
  if (navigator.canShare?.({ files: [file] })) {
    try {
      await navigator.share({ files: [file] });
      return SAVE_RESULT.saved;
    } catch (err) {
      if (err instanceof DOMException && err.name === 'AbortError') return SAVE_RESULT.cancelled;
      if (err instanceof DOMException && err.name === 'NotAllowedError') {
        return SAVE_RESULT.needsTap;
      }
      console.error(err);
    }
  }
  download(file);
  return SAVE_RESULT.saved;
}

function download(file: File) {
  const url = URL.createObjectURL(file);
  const link = document.createElement('a');
  link.href = url;
  link.download = file.name;
  link.click();
  // Safari starts the download after `click` returns, so the URL has to outlive it a little.
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
