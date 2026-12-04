import type { ExecutionDetail, ExecutionSummary } from '../../api/types';
import type { Run, RunStatus } from './types';

/** API status code → the dashboard's status. A RUNNING row that has not started yet is shown as Dispatched. */
export function toRunStatus(status: string, startedAt?: string | null): RunStatus {
  switch (status.toUpperCase()) {
    case 'PARTIAL_SUCCESS': return 'PartialSuccess';
    case 'SUCCEEDED': return 'Succeeded';
    case 'FAILED': return 'Failed';
    case 'QUEUED': return 'Queued';
    case 'DISPATCHED': return 'Dispatched';
    case 'RUNNING': return startedAt ? 'Running' : 'Dispatched';
    default: return startedAt ? 'Running' : 'Dispatched';
  }
}

/** Dashboard status → API filter value. */
export function toApiStatus(status: RunStatus): string {
  return status === 'PartialSuccess' ? 'PARTIAL_SUCCESS' : status.toUpperCase();
}

export function toRun(execution: ExecutionSummary | ExecutionDetail, formatDate: (value: string | null) => string): Run {
  const pipelineType = 'pipelineType' in execution ? execution.pipelineType : null;
  return {
    id: execution.executionId,
    pipeline: execution.pipelineId ?? pipelineType ?? '—',
    requestedAt: formatDate(execution.requestedAt),
    startedAt: execution.startedAt ? formatDate(execution.startedAt) : null,
    finishedAt: execution.finishedAt ? formatDate(execution.finishedAt) : null,
    status: toRunStatus(execution.status, execution.startedAt),
    errorMessage: execution.errorMessage,
    sourceFile: execution.sourceFile,
    failedStepId: execution.failedStepId,
    totalRecords: execution.totalRecords,
    validRecords: execution.validRecords,
    rejectedRecords: execution.rejectedRecords,
  };
}

export const FINISHED: RunStatus[] = ['Succeeded', 'PartialSuccess', 'Failed'];
