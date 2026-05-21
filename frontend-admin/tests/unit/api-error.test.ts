import { describe, expect, it } from 'vitest';
import { formatApiFailure } from '../../src/utils/api-error';

describe('formatApiFailure', () => {
  it('keeps backend message, error code, trace id, request id, and required action visible', () => {
    const message = formatApiFailure(
      {
        response: {
          data: {
            message: 'License signature verification failed',
            code: 'LICENSE_INVALID',
            traceId: 'trace-001',
            requestId: 'request-001',
            requiredAction: 'upload_valid_license'
          }
        }
      },
      'Upload failed'
    );

    expect(message).toBe(
      'License signature verification failed · code=LICENSE_INVALID · traceId=trace-001 · requestId=request-001 · requiredAction=upload_valid_license'
    );
  });

  it('uses the fallback when the error has no structured message', () => {
    expect(formatApiFailure(undefined, 'Load failed')).toBe('Load failed');
  });

  it('keeps response header request id visible when the backend returns a plain Result body', () => {
    const message = formatApiFailure(
      {
        response: {
          data: { message: 'License public key is invalid', code: 'PUBLIC_KEY_INVALID' },
          headers: { 'x-request-id': 'request-from-header' }
        }
      },
      'Upload failed'
    );

    expect(message).toBe('License public key is invalid · code=PUBLIC_KEY_INVALID · requestId=request-from-header');
  });
});
