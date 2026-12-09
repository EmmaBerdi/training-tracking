import type { BlockKind, BlockKindInput } from '../types';
import { API_FAILURE, call, request } from './base';

const PATH = '/block-kinds';

/** The status for an account that already has as many own kinds as the server keeps. */
const KINDS_FULL_STATUS = 422;

/** The shared kinds first, then the account's own. */
export function loadBlockKinds(): Promise<BlockKind[] | null> {
  return request<BlockKind[]>(PATH);
}

/** The refusals the user can act on: a label already in the list, and no room for more kinds. */
export type SaveBlockKindResult = BlockKind | 'label-taken' | 'full' | 'failed';

/** Creates an own kind, or with `id` renames and recolours one. */
export async function saveBlockKind(
  input: BlockKindInput,
  id?: string,
): Promise<SaveBlockKindResult> {
  const result = await call<BlockKind>(id == null ? PATH : `${PATH}/${id}`, {
    method: id == null ? 'POST' : 'PUT',
    body: input,
  });
  if (result.ok) return result.data;
  if (result.kind === API_FAILURE.conflict) return 'label-taken';
  if (result.status === KINDS_FULL_STATUS) return 'full';
  return 'failed';
}

/** `'in-use'` while a block the server has still uses it. */
export async function deleteBlockKind(id: string): Promise<'ok' | 'in-use' | 'failed'> {
  const result = await call(`${PATH}/${id}`, { method: 'DELETE' });
  if (result.ok) return 'ok';
  return result.kind === API_FAILURE.conflict ? 'in-use' : 'failed';
}
