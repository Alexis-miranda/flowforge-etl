/** Response shapes of the FlowForge API. Dates are ISO-8601 strings. */

export type Page<T> = { items: T[]; page: number; size: number; totalItems: number };

export type ExecutionStatusCode =
  'QUEUED' | 'DISPATCHED' | 'RUNNING' | 'SUCCEEDED' | 'PARTIAL_SUCCESS' | 'FAILED';

export type ExecutionSummary = {
  executionId: string;
  pipelineType: string;
  pipelineId: string | null;
  status: string;
  failedStepId: string | null;
  errorMessage: string | null;
  requestedAt: string | null;
  startedAt: string | null;
  finishedAt: string | null;
  sourceFile: string | null;
  totalRecords: number;
  validRecords: number;
  rejectedRecords: number;
};

/** GET /api/executions/{id}: same data as a summary, without the pipeline type. */
export type ExecutionDetail = Omit<ExecutionSummary, 'pipelineType'>;

export type ExecutionSearch = {
  status?: string;
  pipeline?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
};

export type ExecutionStatistics = {
  from: string | null;
  to: string | null;
  executions: number;
  byStatus: Record<string, number>;
  byPipeline: Record<string, number>;
  totalRecords: number;
  validRecords: number;
  rejectedRecords: number;
  /** Rejected / processed records, 0..1. */
  rejectionRate: number;
};

export type PersistedStep = {
  stepId: string;
  status: string;
  startedAt?: string | null;
  finishedAt?: string | null;
  failureClassification?: string | null;
  errorMessage?: string | null;
  skipReason?: string | null;
};

export type ExecutionSteps = { executionId: string; status: string; steps: PersistedStep[] };

export type CashRecord = {
  sourceRowNumber: number;
  accountCode: string | null;
  adjustmentId: string | null;
  currency: string | null;
  amount: string | null;
  rawRecord: string | null;
  processingStatus?: string;
  rejectionReason: string | null;
};

export type ExecutionRecords = { executionId: string; sourceFile: string | null; records: CashRecord[] };

export type PipelineParameter = { name: string; description: string; required: boolean };

export type PipelineDescriptor = {
  type: string;
  definitionId: string;
  name: string;
  description: string;
  parameters: PipelineParameter[];
};

export type PipelineOverview = { pipeline: PipelineDescriptor; latestExecution: ExecutionSummary | null };

export type SystemInfo = {
  version: string | null;
  builtAt: string | null;
  database: { available: boolean; product: string | null; version: string | null };
  backlog: { pendingRequests: number; oldestPendingRequestAt: string | null; runningExecutions: number } | null;
  oldestPendingRequestAgeSeconds: number | null;
  uploads: { maxBytes: number; defaultBackOfficeCode: string };
};

export type CurrentUser = { username: string; roles: string[] };

export type Role = 'ADMIN' | 'VIEWER';

export type UserAccount = { username: string; role: Role; enabled: boolean; createdAt: string };

export type Submission = { executionId: string; status: string; pipelineType: string; requestedAt: string };

export type Source = {
  sourceCode: string;
  displayName: string;
  countryCode: string;
  functionalArea: string;
  formatCode: string;
  fileExtension: string;
  delimiter: string;
  hasHeader: boolean;
  enabled: boolean;
  createdAt?: string;
};

export type NewSource = Omit<Source, 'enabled' | 'createdAt'>;

export type Receipt = {
  acknowledgementId: string;
  sourceFile: string;
  backOfficeCode: string;
  outputFileName: string;
  payloadSha256: string;
  status: 'ACCEPTED' | 'REJECTED' | string;
  recordCount: number;
  acceptedCount: number;
  rejectedCount: number;
  rejectionReason: string | null;
  receivedAt: string;
};
