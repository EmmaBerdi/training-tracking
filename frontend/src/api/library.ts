import type { BlockKind, ExerciseType, LibraryExercise } from '../types';
import { request } from './base';

export interface LibraryFilter {
  query: string;
  type?: ExerciseType;
  blockKind?: BlockKind;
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
  return request<LibraryExercise[]>(`/library${search ? `?${search}` : ''}`);
}
