import { apiRequest } from './client';
import type {
  CurrentUser, ExecutionDetail, ExecutionRecords, ExecutionSearch, ExecutionStatistics,
  ExecutionSteps, ExecutionSummary, NewSource, Page, PipelineOverview, Receipt, Role, Source,
  Submission, SystemInfo, UserAccount,
} from './types';

type Signal = { signal?: AbortSignal };

const segment = encodeURIComponent;

/** Builds "?a=1&b=2" from the defined, non-empty values only. */
export function queryString(params: Record<string, string | number | undefined | null>): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') query.set(key, String(value));
  }
  const text = query.toString();
  return text ? `?${text}` : '';
}

export const authApi = {
  me: (authorizationOverride?: string) =>
    apiRequest<CurrentUser>('/api/auth/me', { authorizationOverride }),
};

export const executionsApi = {
  search: (criteria: ExecutionSearch, { signal }: Signal = {}) =>
    apiRequest<Page<ExecutionSummary>>(`/api/executions${queryString(criteria)}`, { signal }),
  statistics: (range: { from?: string; to?: string } = {}, { signal }: Signal = {}) =>
    apiRequest<ExecutionStatistics>(`/api/executions/statistics${queryString(range)}`, { signal }),
  get: (id: string, { signal }: Signal = {}) =>
    apiRequest<ExecutionDetail>(`/api/executions/${segment(id)}`, { signal }),
  steps: (id: string, { signal }: Signal = {}) =>
    apiRequest<ExecutionSteps>(`/api/executions/${segment(id)}/steps`, { signal }),
  records: (id: string, kind: 'accepted' | 'rejected', { signal }: Signal = {}) =>
    apiRequest<ExecutionRecords>(`/api/executions/${segment(id)}/records?kind=${kind}`, { signal }),
};

export const uploadsApi = {
  upload: (file: File, sourceCode?: string) => {
    const headers: Record<string, string> = {
      'Content-Type': 'text/csv',
      'X-File-Name': encodeURIComponent(file.name),
    };
    if (sourceCode) headers['X-Source-Code'] = sourceCode;
    return apiRequest<Submission>('/api/uploads', { method: 'POST', headers, body: file });
  },
};

export const pipelinesApi = {
  list: ({ signal }: Signal = {}) => apiRequest<PipelineOverview[]>('/api/pipelines', { signal }),
};

export const systemApi = {
  info: ({ signal }: Signal = {}) => apiRequest<SystemInfo>('/api/system/info', { signal }),
};

export const usersApi = {
  list: ({ signal }: Signal = {}) => apiRequest<UserAccount[]>('/api/users', { signal }),
  create: (username: string, password: string, role: Role) =>
    apiRequest<UserAccount>('/api/users', { method: 'POST', json: { username, password, role } }),
  setEnabled: (username: string, enabled: boolean) =>
    apiRequest<UserAccount>(`/api/users/${segment(username)}/enabled`, { method: 'PATCH', json: { enabled } }),
  setRole: (username: string, role: Role) =>
    apiRequest<UserAccount>(`/api/users/${segment(username)}`, { method: 'PATCH', json: { role } }),
  changePassword: (username: string, password: string) =>
    apiRequest<void>(`/api/users/${segment(username)}/password`,
      { method: 'PUT', json: { password }, responseType: 'none' }),
};

export const sourcesApi = {
  list: ({ signal }: Signal = {}) => apiRequest<Source[]>('/api/sources', { signal }),
  create: (source: NewSource) => apiRequest<Source>('/api/sources', { method: 'POST', json: source }),
  setEnabled: (sourceCode: string, enabled: boolean) =>
    apiRequest<Source>(`/api/sources/${segment(sourceCode)}/enabled`, { method: 'PATCH', json: { enabled } }),
};

export const frontApi = {
  list: ({ signal }: Signal = {}) => apiRequest<Receipt[]>('/api/front/receipts?limit=100', { signal }),
  receive: (sourceFile: string) =>
    apiRequest<Receipt>('/api/front/receipts', { method: 'POST', json: { sourceFile } }),
  file: (acknowledgementId: string) =>
    apiRequest<Blob>(`/api/front/receipts/${segment(acknowledgementId)}/file`, { responseType: 'blob' }),
};
