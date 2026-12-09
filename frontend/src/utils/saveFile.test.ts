import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { SAVE_RESULT, saveFile } from './saveFile';

const file = new File(['%PDF'], 'Trainingsplaene-2026-12-09.pdf', { type: 'application/pdf' });

describe('saveFile', () => {
  const link = { href: '', download: '', click: vi.fn() };

  beforeEach(() => {
    link.click.mockReset();
    vi.stubGlobal('document', { createElement: vi.fn(() => link) });
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:pdf');
    vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {});
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  const shareThat = (share: () => Promise<void>) =>
    vi.stubGlobal('navigator', { canShare: () => true, share: vi.fn(share) });

  it('downloads the file where nothing can share files', async () => {
    vi.stubGlobal('navigator', {});

    await expect(saveFile(file)).resolves.toBe(SAVE_RESULT.saved);
    expect(link.download).toBe(file.name);
    expect(link.href).toBe('blob:pdf');
    expect(link.click).toHaveBeenCalledOnce();
  });

  it('opens the share sheet where the device has one for files', async () => {
    shareThat(() => Promise.resolve());

    await expect(saveFile(file)).resolves.toBe(SAVE_RESULT.saved);
    expect(navigator.share).toHaveBeenCalledWith({ files: [file] });
    expect(link.click).not.toHaveBeenCalled();
  });

  it('leaves it at that when the share sheet is closed', async () => {
    shareThat(() => Promise.reject(new DOMException('', 'AbortError')));

    await expect(saveFile(file)).resolves.toBe(SAVE_RESULT.cancelled);
    expect(link.click).not.toHaveBeenCalled();
  });

  it('asks for another tap when the share sheet needs one', async () => {
    shareThat(() => Promise.reject(new DOMException('', 'NotAllowedError')));

    await expect(saveFile(file)).resolves.toBe(SAVE_RESULT.needsTap);
    expect(link.click).not.toHaveBeenCalled();
  });

  it('falls back to a download when sharing fails otherwise', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    shareThat(() => Promise.reject(new TypeError('no')));

    await expect(saveFile(file)).resolves.toBe(SAVE_RESULT.saved);
    expect(link.click).toHaveBeenCalledOnce();
  });
});
