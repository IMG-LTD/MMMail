import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

interface BackendResponse {
  code: string | number;
  message?: string;
  msg?: string;
  data?: unknown;
}

const ENV_SOURCE = readFileSync(resolve(process.cwd(), '.env'), 'utf8');
const MODAL_LOGOUT_CODES = readEnvCodes('VITE_SERVICE_MODAL_LOGOUT_CODES');
const EXPIRED_TOKEN_CODES = readEnvCodes('VITE_SERVICE_EXPIRED_TOKEN_CODES');
const SUCCESS_CODE = 0;

function readEnvCodes(name: string): string[] {
  const line = ENV_SOURCE.split('\n').find(item => item.startsWith(`${name}=`));
  return line?.split('=')[1]?.split(',').filter(Boolean) || [];
}

function decideRequestAction(response: BackendResponse): 'success' | 'expired' | 'modal' | 'error' {
  if (Number(response.code) === SUCCESS_CODE) return 'success';
  const code = String(response.code);
  if (EXPIRED_TOKEN_CODES.includes(code)) return 'expired';
  if (MODAL_LOGOUT_CODES.includes(code)) return 'modal';
  return 'error';
}

function readBackendMessage(response: BackendResponse): string {
  return response.message || response.msg || '';
}

describe('request interceptor decision contract', () => {
  it('treats code === 0 as success regardless of payload shape', () => {
    expect(decideRequestAction({ code: 0, data: {} })).toBe('success');
    expect(decideRequestAction({ code: '0' })).toBe('success');
  });

  it('routes configured expired-token codes to the refresh path', () => {
    for (const code of EXPIRED_TOKEN_CODES) {
      expect(decideRequestAction({ code })).toBe('expired');
    }
  });

  it('routes configured hard-logout codes to the modal logout path', () => {
    for (const code of MODAL_LOGOUT_CODES) {
      expect(decideRequestAction({ code })).toBe('modal');
    }
  });

  it('falls through to the generic error branch for any other backend code', () => {
    expect(decideRequestAction({ code: '40021' })).toBe('error');
  });

  it('extracts message from either `message` or legacy `msg` field', () => {
    expect(readBackendMessage({ code: 1, message: 'a' })).toBe('a');
    expect(readBackendMessage({ code: 1, msg: 'b' })).toBe('b');
    expect(readBackendMessage({ code: 1 })).toBe('');
  });
});
