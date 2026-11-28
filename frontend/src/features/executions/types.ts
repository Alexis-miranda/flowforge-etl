export type RunStatus = 'Queued' | 'Dispatched' | 'Running' | 'Succeeded' | 'Failed';

export type ExecutionFilter = 'All runs' | RunStatus;

export type Run = {
  id: string;
  pipeline: string;
  requestedAt: string;
  startedAt: string | null;
  finishedAt: string | null;
  status: RunStatus;
  errorMessage?: string | null;
  sourceFile?: string | null;
  failedStepId?: string | null;
};
