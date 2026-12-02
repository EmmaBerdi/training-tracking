import type { AppState } from '../types';
import { call, type ApiResult } from './base';

/** The state as the server holds it, with the revision a save based on it has to name. */
export interface RemoteState {
  state: AppState;
  revision: number;
}

export async function loadState(): Promise<ApiResult<RemoteState>> {
  const result = await call<AppState & { revision: number }>('/state');
  if (!result.ok) return result;
  const { plan, logs, revision } = result.data;
  return { ok: true, data: { state: { plan, logs }, revision } };
}

/** A 409 means someone saved since `revision`; the answer holds the revision to base on next. */
export function saveState(
  state: AppState,
  revision: number,
): Promise<ApiResult<{ revision: number }>> {
  return call<{ revision: number }>('/state', { method: 'PUT', body: { ...state, revision } });
}
