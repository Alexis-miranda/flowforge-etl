import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../api/client';
import type { ExecutionDetail, ExecutionRecords, Page, ExecutionSummary, Submission } from '../api/types';
import { rejectionReason, validateCashCsv } from './cashRules';
import { handleDemoRequest, resetDemoServer } from './demoServer';
import { SAMPLE_FILES } from './sampleFiles';

// Node's setImmediate (not in the DOM typings), left unfaked by the fake-timer setup below.
const realImmediate = (globalThis as unknown as { setImmediate: (callback: () => void) => void }).setImmediate;

async function call<T>(path: string, options: Parameters<typeof handleDemoRequest>[1] = {}): Promise<T> {
  // The simulator waits on timers (latency) and on real promises (SHA-256): keep advancing
  // the fake clock until the request settles.
  let settled = false;
  const pending = handleDemoRequest(path, options).finally(() => { settled = true; });
  pending.catch(() => undefined); // observed below; avoids an unhandled-rejection warning
  const deadline = performance.now() + 4000;
  while (!settled && performance.now() < deadline) {
    await vi.advanceTimersByTimeAsync(50);
    await new Promise<void>(resolve => realImmediate(resolve)); // real tick: lets crypto.subtle finish
  }
  return await pending as T;
}

function upload(name: string, content: string) {
  return call<Submission>('/api/uploads', {
    method: 'POST',
    headers: { 'X-File-Name': encodeURIComponent(name), 'Content-Type': 'text/csv' },
    body: new File([content], name, { type: 'text/csv' }),
  });
}

describe('Cash rules (browser copy)', () => {
  it('gives the same rejection reasons as the Java validator', () => {
    expect(rejectionReason({ accountCode: '', adjustmentId: 'A', currency: 'EUR', amount: '1' })).toBe('Missing accountCode');
    expect(rejectionReason({ accountCode: 'X', adjustmentId: ' ', currency: 'EUR', amount: '1' })).toBe('Missing adjustmentId');
    expect(rejectionReason({ accountCode: 'X', adjustmentId: 'A', currency: 'XYZ', amount: '1' })).toBe('Unsupported currency: XYZ');
    expect(rejectionReason({ accountCode: 'X', adjustmentId: 'A', currency: ' gbp ', amount: '0' })).toBeNull();
    expect(rejectionReason({ accountCode: 'X', adjustmentId: 'A', currency: 'EUR', amount: 'abc' })).toBe('Invalid amount: abc');
    expect(rejectionReason({ accountCode: 'X', adjustmentId: 'A', currency: 'EUR', amount: '-5.00' })).toBe('Amount must be zero or positive: -5.00');
  });

  it('classifies the mixed sample file and keeps quoted commas', () => {
    const result = validateCashCsv(SAMPLE_FILES[1].content);
    expect(result.accepted.map(record => record.accountCode)).toContain('ACC,2012');
    expect(result.accepted).toHaveLength(5);
    expect(result.rejected).toHaveLength(7);
  });

  it('reports missing headers', () => {
    expect(validateCashCsv('a,b\n1,2\n').error).toMatch(/Missing required CSV headers/);
  });
});

describe('demo API', () => {
  beforeEach(() => {
    // Only the timers the simulator uses: setImmediate stays real for the loop in call().
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'] });
    resetDemoServer();
  });
  afterEach(() => { vi.useRealTimers(); });

  it('starts with seeded executions in every interesting state', async () => {
    const page = await call<Page<ExecutionSummary>>('/api/executions?size=20');
    const statuses = page.items.map(item => item.status);
    expect(statuses).toEqual(expect.arrayContaining(['SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED']));
    expect(page.items[0].sourceFile).toMatch(/\.[0-9a-f]{8}\.csv$/);
  });

  it('runs an uploaded file asynchronously and exposes its rejected records', async () => {
    const content = 'accountCode,adjustmentId,currency,amount\nA1,J1,EUR,10\nA2,J2,EUR,oops\n';
    const submission = await upload('mine.csv', content);
    expect(submission.status).toBe('QUEUED');

    await vi.advanceTimersByTimeAsync(6000);
    const detail = await call<ExecutionDetail>(`/api/executions/${submission.executionId}`);
    expect(detail.status).toBe('PARTIAL_SUCCESS');
    expect(detail.validRecords).toBe(1);
    const rejected = await call<ExecutionRecords>(`/api/executions/${submission.executionId}/records?kind=rejected`);
    expect(rejected.records[0].rejectionReason).toBe('Invalid amount: oops');
  });

  it('refuses identical content under another name with 409, like the real API', async () => {
    await expect(upload('renamed.csv', SAMPLE_FILES[0].content)).rejects.toMatchObject({ status: 409 });
  });

  it('rejects non-CSV names and unknown routes', async () => {
    await expect(upload('notes.txt', 'x')).rejects.toBeInstanceOf(ApiError);
    await expect(call('/api/nothing')).rejects.toMatchObject({ status: 404 });
  });

  it('accepts any non-empty login as an ADMIN of the visitor\'s own copy', async () => {
    const me = await call<{ roles: string[] }>('/api/auth/me', { headers: { Authorization: `Basic ${btoa('visitor:x')}` } });
    expect(me.roles).toEqual(['ADMIN']);
    await expect(call('/api/auth/me', { headers: {} })).rejects.toMatchObject({ status: 401 });
  });
});
