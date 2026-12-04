import { vi } from 'vitest';

type Reply = { status?: number; body?: unknown };
/** 'offline' makes fetch reject the way a browser does when the server is down. */
type Route = (url: URL, init: RequestInit) => Reply | 'offline' | undefined;

/**
 * Replaces fetch with a router of canned API replies and records every call,
 * so tests can assert both what the UI shows and what it sent.
 */
export function mockApi(route: Route) {
  const calls: { url: URL; init: RequestInit }[] = [];
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
    const url = new URL(String(input));
    calls.push({ url, init });
    const answer = route(url, init);
    if (answer === 'offline') throw new TypeError('Failed to fetch');
    const reply = answer ?? { status: 404, body: { status: 404, detail: 'Not mocked' } };
    const status = reply.status ?? 200;
    return new Response(status === 204 ? null : JSON.stringify(reply.body ?? {}), {
      status, headers: { 'Content-Type': status >= 400 ? 'application/problem+json' : 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fetchMock);
  return { calls, fetchMock };
}

export function header(init: RequestInit, name: string): string | undefined {
  return (init.headers as Record<string, string> | undefined)?.[name];
}
