import { API_FAILURE, authorizedFetch, failureKind, type ApiResult } from './base';

/** The server's cap on plans per export; each one costs render time on the Pi. */
export const MAX_EXPORT_PLANS = 50;

export interface PlanExportOptions {
  warmup: boolean;
  notes: boolean;
  logColumns: boolean;
}

/** The plans, by day key, as one PDF. Every plan has to be saved on the server already. */
export async function exportPlans(
  dayKeys: string[],
  options: PlanExportOptions,
): Promise<ApiResult<Blob>> {
  const path = '/plans/export';
  try {
    const res = await authorizedFetch(path, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ dayKeys, ...options }),
    });
    if (!res.ok) {
      console.error(`HTTP ${res.status} on POST ${path}`);
      return { ok: false, kind: failureKind(res.status), status: res.status };
    }
    return { ok: true, data: await res.blob() };
  } catch (err) {
    console.error(err);
    return { ok: false, kind: API_FAILURE.offline };
  }
}
