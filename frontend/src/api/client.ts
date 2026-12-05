/**
 * The single place that talks HTTP to the FlowForge API.
 *
 * Credentials live in this module, not in React state: components never see the
 * Authorization header, and nothing is written to localStorage, so a page reload
 * signs the user out (the same behaviour as before, now in one place).
 */
import { DEMO_MODE } from '../demo/demoMode';

export const API_BASE: string = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

let authorization: string | null = null;
let unauthorizedHandler: (() => void) | null = null;

export function basicAuthorization(username: string, password: string): string {
  // btoa only accepts Latin-1, so encode the UTF-8 bytes first.
  const bytes = new TextEncoder().encode(`${username}:${password}`);
  return `Basic ${btoa(Array.from(bytes, byte => String.fromCharCode(byte)).join(''))}`;
}

export function setCredentials(header: string | null): void {
  authorization = header;
}

export function hasCredentials(): boolean {
  return authorization !== null;
}

/** Called when a signed-in request gets 401, e.g. the account was disabled meanwhile. */
export function onUnauthorized(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

/** An HTTP error from the API, carrying the RFC 9457 Problem Detail text when there is one. */
export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message);
    this.name = 'ApiError';
  }
}

type RequestOptions = {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH';
  /** Sent as JSON. */
  json?: unknown;
  /** Sent as is (e.g. a File for uploads). */
  body?: BodyInit;
  headers?: Record<string, string>;
  signal?: AbortSignal;
  /** Overrides the stored credentials; used to check a login before keeping it. */
  authorizationOverride?: string;
  responseType?: 'json' | 'blob' | 'none';
};

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = { ...options.headers };
  const credentials = options.authorizationOverride ?? authorization;
  if (credentials) headers.Authorization = credentials;
  let body = options.body;
  if (options.json !== undefined) {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(options.json);
  }

  if (DEMO_MODE) {
    // Public demo build: no backend, an in-browser simulation answers instead. The dynamic
    // import keeps the simulator in its own chunk, and a normal build drops this branch.
    const { handleDemoRequest } = await import('../demo/demoServer');
    return await handleDemoRequest(path, { ...options, headers }) as T;
  }

  const response = await fetch(`${API_BASE}${path}`, {
    method: options.method ?? 'GET',
    headers,
    body,
    signal: options.signal,
    cache: 'no-store',
  });

  if (!response.ok) {
    if (response.status === 401 && !options.authorizationOverride && authorization) {
      unauthorizedHandler?.();
    }
    throw new ApiError(response.status, await problemMessage(response));
  }
  switch (options.responseType ?? 'json') {
    case 'none': return undefined as T;
    case 'blob': return await response.blob() as T;
    default: return response.status === 204 ? undefined as T : await response.json() as T;
  }
}

async function problemMessage(response: Response): Promise<string> {
  try {
    const problem = await response.json() as { detail?: string; title?: string };
    return problem.detail || problem.title || `HTTP ${response.status}`;
  } catch {
    return `HTTP ${response.status}`;
  }
}

export function isAbort(error: unknown): boolean {
  return error instanceof DOMException && error.name === 'AbortError'
    || error instanceof Error && error.name === 'AbortError';
}
