import { describe, expect, it } from 'vitest';
import { REG_EMAIL } from '@/constants/reg';

describe('REG_EMAIL', () => {
  it('accepts backend-valid e2e account emails with hyphenated local parts', () => {
    expect(REG_EMAIL.test('e2e-wallet-v212-flow@mmmail.local')).toBe(true);
    expect(REG_EMAIL.test('user.name+tag@example-domain.com')).toBe(true);
  });

  it('rejects malformed email boundaries', () => {
    expect(REG_EMAIL.test('-user@example.com')).toBe(false);
    expect(REG_EMAIL.test('user@example-.com')).toBe(false);
  });
});
