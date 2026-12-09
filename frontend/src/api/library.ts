import type { BlockKindKey, ExerciseType, LibraryEntryInput, LibraryExercise } from '../types';
import { API_FAILURE, call, request, requestOk } from './base';

const PATH = '/library';

/** What the backend answers when the caller's library is at `MAX_LIBRARY_ENTRIES`. */
const LIBRARY_FULL_STATUS = 422;

export interface LibraryFilter {
  query: string;
  type?: ExerciseType;
  blockKind?: BlockKindKey;
}

/** The first matches only, names starting with the query first; `null` when the call failed. */
export function searchLibrary({
  query,
  type,
  blockKind,
}: LibraryFilter): Promise<LibraryExercise[] | null> {
  const params = new URLSearchParams();
  if (query.trim()) params.set('q', query.trim());
  if (type) params.set('type', type);
  if (blockKind) params.set('blockKind', blockKind);
  const search = params.toString();
  return request<LibraryExercise[]>(`${PATH}${search ? `?${search}` : ''}`);
}

/**
 * The two refusals the user can act on are told apart: a name that's taken — by another entry of
 * theirs, or, when sharing, by one everyone already sees — and a library that has reached its limit.
 */
export type SaveLibraryEntryResult = LibraryExercise | 'name-taken' | 'full' | 'failed';

/** Creates an entry, or with `id` replaces the caller's own one. */
export async function saveLibraryEntry(
  input: LibraryEntryInput,
  id?: string,
): Promise<SaveLibraryEntryResult> {
  const result = await call<LibraryExercise>(id == null ? PATH : `${PATH}/${id}`, {
    method: id == null ? 'POST' : 'PUT',
    body: input,
  });
  if (result.ok) return result.data;
  if (result.kind === API_FAILURE.conflict) return 'name-taken';
  if (result.status === LIBRARY_FULL_STATUS) return 'full';
  return 'failed';
}

/**
 * Picking an entry for the plan: its setup photos as the user's own, copied to them unless the entry
 * is theirs. `'quota'` when they have no room for more photos.
 */
export async function pickLibraryEntry(id: string): Promise<string[] | 'quota' | 'failed'> {
  const result = await call<{ imageIds: string[] }>(`${PATH}/${id}/pick`, { method: 'POST' });
  if (result.ok) return result.data.imageIds;
  return result.kind === API_FAILURE.conflict ? 'quota' : 'failed';
}

export function deleteLibraryEntry(id: string): Promise<boolean> {
  return requestOk(`${PATH}/${id}`, { method: 'DELETE' });
}
