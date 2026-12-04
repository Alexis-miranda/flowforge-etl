import { describe, expect, it } from 'vitest';
import { toApiStatus, toRun, toRunStatus } from './mapping';

describe('execution mapping', () => {
  it.each([
    ['QUEUED', null, 'Queued'],
    ['DISPATCHED', null, 'Dispatched'],
    ['RUNNING', '2026-01-01T00:00:00Z', 'Running'],
    ['RUNNING', null, 'Dispatched'],
    ['SUCCEEDED', 'x', 'Succeeded'],
    ['PARTIAL_SUCCESS', 'x', 'PartialSuccess'],
    ['FAILED', 'x', 'Failed'],
  ])('%s (started %s) is shown as %s', (status, startedAt, expected) => {
    expect(toRunStatus(status, startedAt)).toBe(expected);
  });

  it('maps dashboard statuses back to API filters', () => {
    expect(toApiStatus('PartialSuccess')).toBe('PARTIAL_SUCCESS');
    expect(toApiStatus('Queued')).toBe('QUEUED');
  });

  it('falls back to the pipeline type while the execution has not started', () => {
    const run = toRun({
      executionId: 'e1', pipelineType: 'cash', pipelineId: null, status: 'QUEUED', failedStepId: null,
      errorMessage: null, requestedAt: '2026-01-01T00:00:00Z', startedAt: null, finishedAt: null,
      sourceFile: 'in.csv', totalRecords: 0, validRecords: 0, rejectedRecords: 0,
    }, value => value ?? '—');
    expect(run).toMatchObject({ id: 'e1', pipeline: 'cash', status: 'Queued', startedAt: null, sourceFile: 'in.csv' });
  });
});
