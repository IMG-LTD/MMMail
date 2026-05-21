const DETAIL_SEPARATOR = ' · ';

type ApiFailureKey = 'code' | 'traceId' | 'requestId' | 'requiredAction';

const DETAIL_KEYS: readonly ApiFailureKey[] = ['code', 'traceId', 'requestId', 'requiredAction'];
const MESSAGE_KEYS = ['message', 'msg', 'error', 'reason'] as const;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}

function stringifyValue(value: unknown): string {
  if (typeof value === 'string') return value.trim();
  if (typeof value === 'number' || typeof value === 'boolean') return String(value);
  return '';
}

function firstText(record: Record<string, unknown>, keys: readonly string[]): string {
  for (const key of keys) {
    const text = stringifyValue(record[key]);
    if (text) return text;
  }

  return '';
}

function responsePayload(error: Record<string, unknown>): unknown {
  const response = error.response;
  if (isRecord(response) && response.data !== undefined) return response.data;
  if (error.data !== undefined) return error.data;
  return error;
}

function errorRecord(error: unknown): Record<string, unknown> | null {
  if (!isRecord(error)) return null;

  const payload = responsePayload(error);
  if (isRecord(payload)) return payload;

  const message = stringifyValue(payload || error.message);
  return message ? { message } : error;
}

function detailParts(record: Record<string, unknown>): string[] {
  return DETAIL_KEYS.flatMap(key => {
    const text = stringifyValue(record[key]);
    return text ? [`${key}=${text}`] : [];
  });
}

export function formatApiFailure(error: unknown, fallback: string): string {
  const record = errorRecord(error);
  if (!record) return fallback;

  const message = firstText(record, MESSAGE_KEYS) || fallback;
  const details = detailParts(record);

  return details.length ? [message, ...details].join(DETAIL_SEPARATOR) : message;
}
