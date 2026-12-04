import type { ExecutionSummary, Page, SystemInfo } from '../api/types';

export const systemInfo: SystemInfo = {
  version: '0.1.0-SNAPSHOT', builtAt: '2026-12-01T10:00:00Z',
  database: { available: true, product: 'PostgreSQL', version: '17.2' },
  backlog: { pendingRequests: 2, oldestPendingRequestAt: '2026-12-01T10:00:00Z', runningExecutions: 1 },
  oldestPendingRequestAgeSeconds: 30, uploads: { maxBytes: 26214400, defaultBackOfficeCode: 'BNYM' },
};

export const execution = (overrides: Partial<ExecutionSummary> = {}): ExecutionSummary => ({
  executionId: '11111111-1111-1111-1111-111111111111', pipelineType: 'cash', pipelineId: 'cash-etl',
  status: 'PARTIAL_SUCCESS', failedStepId: null, errorMessage: null,
  requestedAt: '2026-12-01T10:00:00Z', startedAt: '2026-12-01T10:00:01Z', finishedAt: '2026-12-01T10:00:05Z',
  sourceFile: 'cash-input.csv', totalRecords: 12, validRecords: 5, rejectedRecords: 7, ...overrides,
});

export const page = <T,>(items: T[]): Page<T> => ({ items, page: 0, size: 50, totalItems: items.length });

export const me = (roles: string[]) => ({ username: 'tester', roles });
