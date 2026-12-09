import type { LibraryExercise, UserStatus } from '../types';
import { API_FAILURE, authorizedFetch, call, request } from './base';

/** What an admin may see of an account: its metadata, never its plans, logs or images. */
export interface AdminUser {
  id: string;
  email: string;
  displayName: string | null;
  status: UserStatus;
  admin: boolean;
  createdAt: string;
  lastLoginAt: string | null;
  /** When the newest invitation runs out, for an account still invited. */
  invitationExpiresAt: string | null;
  /** When an account its owner deleted is removed for good; otherwise null. */
  deletionDueAt: string | null;
}

/**
 * `invitationUrl` is only set when the mail couldn't go out. The token is stored hashed, so this
 * answer is the only time the link can be shown.
 */
export interface Invitation {
  user: AdminUser;
  invitationUrl: string | null;
}

/**
 * `conflict` is the backend's 409: the address already has an account, the action targets the
 * admin's own account, or the account's status changed since the list was loaded.
 */
export type AdminResult<T> = T | 'conflict' | 'failed';

async function post<T>(path: string, body?: unknown): Promise<AdminResult<T>> {
  const result = await call<T>(path, { method: 'POST', body });
  if (result.ok) return result.data;
  return result.kind === API_FAILURE.conflict ? 'conflict' : 'failed';
}

export function listUsers(): Promise<AdminUser[] | null> {
  return request<AdminUser[]>('/admin/users');
}

export function inviteUser(email: string, displayName?: string): Promise<AdminResult<Invitation>> {
  return post('/admin/users', { email, displayName: displayName || undefined });
}

export function resendInvitation(id: string): Promise<AdminResult<Invitation>> {
  return post(`/admin/users/${id}/invitation`);
}

export function deactivateUser(id: string): Promise<AdminResult<AdminUser>> {
  return post(`/admin/users/${id}/deactivate`);
}

export function reactivateUser(id: string): Promise<AdminResult<AdminUser>> {
  return post(`/admin/users/${id}/reactivate`);
}

export type DeleteResult = 'ok' | 'mismatch' | 'failed';

/**
 * `confirmEmail` repeats the address, so a mixed-up id can't delete the wrong account; it goes in
 * the body to stay out of access logs.
 */
export async function deleteUser(id: string, confirmEmail: string): Promise<DeleteResult> {
  const result = await call(`/admin/users/${id}`, { method: 'DELETE', body: { confirmEmail } });
  if (result.ok) return 'ok';
  return result.kind === API_FAILURE.invalid ? 'mismatch' : 'failed';
}

/**
 * A photo for the built-in library, owned by no account; it shows once a built-in entry is given it
 * with `setLibraryPhotos`. `null` on any failure.
 */
export async function uploadLibraryPhoto(blob: Blob): Promise<string | null> {
  const body = new FormData();
  // The filename is required by the multipart format but ignored — the bytes decide the type.
  body.append('file', blob, 'setup.jpg');
  try {
    // No Content-Type header: the browser sets it itself to include the multipart boundary.
    const res = await authorizedFetch('/admin/library/images', { method: 'POST', body });
    if (!res.ok) throw new Error(`HTTP ${res.status} on POST /admin/library/images`);
    return ((await res.json()) as { id: string }).id;
  } catch (err) {
    console.error(err);
    return null;
  }
}

/** Replaces a built-in entry's photos with these library photos, in order. */
export function setLibraryPhotos(id: string, imageIds: string[]): Promise<LibraryExercise | null> {
  return request<LibraryExercise>(`/admin/library/${id}/images`, {
    method: 'PUT',
    body: { imageIds },
  });
}
