import { describe, expect, it, vi } from 'vitest';
import { ApiError, apiRequest, basicAuthorization, onUnauthorized, setCredentials } from './client';
import { queryString, usersApi } from './endpoints';
import { header, mockApi } from '../test/fetchMock';

describe('API client', () => {
  it('sends the stored credentials and parses JSON', async () => {
    const { calls } = mockApi(() => ({ body: { ok: true } }));
    setCredentials('Basic abc');

    await expect(apiRequest('/api/x')).resolves.toEqual({ ok: true });
    expect(header(calls[0].init, 'Authorization')).toBe('Basic abc');
    expect(calls[0].url.pathname).toBe('/api/x');
  });

  it('turns a Problem Detail into an ApiError with its detail text', async () => {
    mockApi(() => ({ status: 409, body: { status: 409, title: 'Conflict', detail: 'Username already exists' } }));

    const failure = await apiRequest('/api/users').catch(error => error);
    expect(failure).toBeInstanceOf(ApiError);
    expect(failure).toMatchObject({ status: 409, message: 'Username already exists' });
  });

  it('signs out when a signed-in request is rejected with 401', async () => {
    mockApi(() => ({ status: 401 }));
    const handler = vi.fn();
    onUnauthorized(handler);
    setCredentials('Basic old');

    await expect(apiRequest('/api/executions')).rejects.toBeInstanceOf(ApiError);
    expect(handler).toHaveBeenCalledOnce();
    onUnauthorized(null);
  });

  it('does not sign out when checking a login that fails', async () => {
    mockApi(() => ({ status: 401 }));
    const handler = vi.fn();
    onUnauthorized(handler);

    await expect(apiRequest('/api/auth/me', { authorizationOverride: 'Basic wrong' })).rejects.toThrow();
    expect(handler).not.toHaveBeenCalled();
    onUnauthorized(null);
  });

  it('encodes non-ASCII credentials as UTF-8', () => {
    expect(basicAuthorization('josé', 'contraseña')).toBe(`Basic ${btoa('josÃ©:contraseÃ±a')}`);
  });

  it('builds query strings from defined values only', () => {
    expect(queryString({ status: 'FAILED', pipeline: undefined, from: '', page: 0 })).toBe('?status=FAILED&page=0');
    expect(queryString({})).toBe('');
  });

  it('sends JSON bodies and accepts 204 responses', async () => {
    const { calls } = mockApi(() => ({ status: 204 }));
    await expect(usersApi.changePassword('ana', 'LongPassword123!')).resolves.toBeUndefined();
    expect(calls[0].init.method).toBe('PUT');
    expect(calls[0].url.pathname).toBe('/api/users/ana/password');
    expect(JSON.parse(String(calls[0].init.body))).toEqual({ password: 'LongPassword123!' });
  });
});
