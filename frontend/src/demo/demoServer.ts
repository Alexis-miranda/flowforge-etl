import { ApiError } from '../api/client';
import type {
  CashRecord, ExecutionStatistics, ExecutionSummary, PersistedStep, PipelineOverview, Receipt,
  Role, Source, SystemInfo, UserAccount,
} from '../api/types';
import { validateCashCsv, type ValidationResult } from './cashRules';
import { SAMPLE_FILES } from './sampleFiles';

/**
 * In-browser stand-in for the FlowForge API, used only by the demo build.
 *
 * It answers the same paths with the same JSON shapes as the Spring Boot API, so every
 * screen works unchanged. State lives in memory and resets on page reload. An uploaded CSV
 * is really parsed and validated in the browser with the Cash rules, then the execution
 * moves through QUEUED → RUNNING → final status on a timer, like the asynchronous worker.
 */

type RequestOptions = {
  method?: string;
  json?: unknown;
  body?: BodyInit;
  headers?: Record<string, string>;
  responseType?: 'json' | 'blob' | 'none';
};

type Execution = ExecutionSummary & {
  steps: PersistedStep[];
  accepted: CashRecord[];
  rejected: CashRecord[];
  contentSha256: string;
  outputFileName: string | null;
};

const STEP_IDS = ['extract-cash', 'validate-cash', 'prepare-front-cash', 'persist-cash', 'publish-front-cash'];
const MAX_UPLOAD_BYTES = 1024 * 1024;
const BACK_OFFICE = 'BNYM';

const PIPELINE = {
  type: 'cash',
  definitionId: 'cash-etl',
  name: 'Cash ETL',
  description: 'Validates Cash adjustment CSV files, keeps accepted and rejected rows with their '
    + 'reasons, and publishes a FRONT CSV of the accepted rows.',
  parameters: [
    { name: 'input', description: 'Path of the CSV file to load, readable by the worker', required: true },
    { name: 'backOfficeCode', description: 'Back-office code used in the output file name', required: true },
    { name: 'outputDirectory', description: 'Directory where the FRONT CSV is published', required: true },
    { name: 'sourceFile', description: 'Load identifier; a repeated value is rejected as a duplicate load', required: false },
    { name: 'columns', description: 'FRONT output columns (default accountCode,currency,amount)', required: false },
    { name: 'sourceCode', description: 'Registered source the file belongs to', required: false },
    { name: 'delimiter', description: 'CSV delimiter (default ,)', required: false },
    { name: 'hasHeader', description: 'Whether the CSV has a header row (default true)', required: false },
  ],
};

type Store = {
  executions: Execution[];
  users: (UserAccount & { password: string })[];
  sources: Source[];
  receipts: Receipt[];
  currentUser: string;
};

let storePromise: Promise<Store> | null = null;

function store(): Promise<Store> {
  storePromise ??= seed();
  return storePromise;
}

/** For tests: forget all state, as a page reload would. */
export function resetDemoServer(): void {
  storePromise = null;
}

// ---------------------------------------------------------------------------------------
// Request routing

export async function handleDemoRequest(path: string, options: RequestOptions = {}): Promise<unknown> {
  const data = await store();
  await delay(120 + Math.random() * 180);
  const url = new URL(path, 'http://demo.local');
  const method = options.method ?? 'GET';
  const parts = url.pathname.split('/').filter(Boolean).map(decodeURIComponent); // ['api', ...]
  const [, resource, id, sub] = parts;
  const route = `${method} ${resource}${id !== undefined ? '/:id' : ''}${sub ? `/${sub}` : ''}`;

  switch (route) {
    case 'GET auth/:id': return login(data, options);
    case 'GET executions': return search(data, url.searchParams);
    case 'GET executions/:id':
      if (id === 'statistics') return statistics(data, url.searchParams);
      return detail(find(data, id));
    case 'GET executions/:id/steps': {
      const execution = find(data, id);
      return { executionId: execution.executionId, status: execution.status, steps: execution.steps };
    }
    case 'GET executions/:id/records': {
      const execution = find(data, id);
      const kind = url.searchParams.get('kind');
      if (kind !== 'accepted' && kind !== 'rejected') throw new ApiError(400, 'Invalid request: kind');
      return {
        executionId: execution.executionId, sourceFile: execution.sourceFile,
        records: kind === 'accepted' ? execution.accepted : execution.rejected,
      };
    }
    case 'POST uploads': return upload(data, options);
    case 'GET pipelines': return pipelines(data);
    case 'GET system/:id': return systemInfo(data);
    case 'GET users': return data.users.map(publicUser);
    case 'POST users': return createUser(data, options.json as { username?: string; password?: string; role?: string });
    case 'PATCH users/:id/enabled': return setEnabled(data, id, (options.json as { enabled: boolean }).enabled);
    case 'PATCH users/:id': return setRole(data, id, (options.json as { role: string }).role);
    case 'PUT users/:id/password': return changePassword(data, id, (options.json as { password?: string }).password);
    case 'GET sources': return data.sources;
    case 'POST sources': return createSource(data, options.json as Partial<Source>);
    case 'PATCH sources/:id/enabled': return setSourceEnabled(data, id, (options.json as { enabled: boolean }).enabled);
    case 'GET front/:id': return receipts(data, url.searchParams);
    case 'POST front/:id': return receive(data, (options.json as { sourceFile?: string }).sourceFile);
    default:
      if (resource === 'front' && parts[3] && parts[4] === 'file') return receiptFile(data, parts[3]);
      throw new ApiError(404, 'Not found');
  }
}

// ---------------------------------------------------------------------------------------
// Handlers

function login(data: Store, options: RequestOptions): { username: string; roles: string[] } {
  const header = options.headers?.Authorization ?? '';
  const decoded = header.startsWith('Basic ') ? decodeBasic(header.slice(6)) : null;
  if (!decoded || !decoded.username.trim() || !decoded.password) throw new ApiError(401, 'Unauthorized');
  const username = decoded.username.trim();
  data.currentUser = username;
  if (!data.users.some(user => user.username === username)) {
    data.users.push({ username, role: 'ADMIN', enabled: true, createdAt: new Date().toISOString(), password: decoded.password });
  }
  // Every visitor is an ADMIN of their own copy, so all screens, including upload and
  // user management, can be explored.
  return { username, roles: ['ADMIN'] };
}

function search(data: Store, params: URLSearchParams) {
  const page = Math.max(0, Number(params.get('page') ?? 0));
  const size = Math.min(100, Math.max(1, Number(params.get('size') ?? 20)));
  const items = filtered(data, params).map(summary);
  return { items: items.slice(page * size, page * size + size), page, size, totalItems: items.length };
}

function statistics(data: Store, params: URLSearchParams): ExecutionStatistics {
  const items = filtered(data, params);
  const count = (pick: (execution: Execution) => string) => items.reduce<Record<string, number>>((all, execution) => {
    all[pick(execution)] = (all[pick(execution)] ?? 0) + 1;
    return all;
  }, {});
  const totalRecords = items.reduce((sum, execution) => sum + execution.totalRecords, 0);
  const rejectedRecords = items.reduce((sum, execution) => sum + execution.rejectedRecords, 0);
  return {
    from: params.get('from'), to: params.get('to'), executions: items.length,
    byStatus: count(execution => execution.status), byPipeline: count(execution => execution.pipelineType),
    totalRecords, validRecords: items.reduce((sum, execution) => sum + execution.validRecords, 0), rejectedRecords,
    rejectionRate: totalRecords === 0 ? 0 : rejectedRecords / totalRecords,
  };
}

async function upload(data: Store, options: RequestOptions) {
  const name = decodeURIComponent(options.headers?.['X-File-Name'] ?? '');
  const lower = name.toLowerCase();
  if (!lower.endsWith('.csv') || /[\\/]/.test(name) || name === '.' || name === '..') {
    throw new ApiError(400, 'Only CSV files with a valid filename are accepted');
  }
  const sourceCode = options.headers?.['X-Source-Code'];
  const source = sourceCode ? data.sources.find(candidate => candidate.sourceCode === sourceCode.toUpperCase()) : undefined;
  if (sourceCode && !source) throw new ApiError(404, 'Source not found');
  if (source && !source.enabled) throw new ApiError(409, 'Source is disabled');

  const text = await bodyText(options.body);
  const bytes = new TextEncoder().encode(text).length;
  if (bytes === 0) throw new ApiError(400, 'Uploaded CSV must not be empty');
  if (bytes > MAX_UPLOAD_BYTES) throw new ApiError(413, `CSV exceeds the upload limit of ${MAX_UPLOAD_BYTES} bytes`);

  const hash = await sha256Hex(text);
  const loaded = data.executions.find(execution => execution.contentSha256 === hash && execution.status !== 'FAILED');
  if (loaded) {
    throw new ApiError(409, `A file with identical content has already been loaded as ${loaded.sourceFile}`);
  }

  const execution = newExecution(name, hash, new Date());
  data.executions.unshift(execution);
  simulateRun(execution, validateCashCsv(text, source?.delimiter ?? ',', source?.hasHeader ?? true));
  return { executionId: execution.executionId, status: 'QUEUED', pipelineType: 'cash', requestedAt: execution.requestedAt };
}

function pipelines(data: Store): PipelineOverview[] {
  const latest = [...data.executions].sort(byRequestedDesc)[0];
  return [{ pipeline: PIPELINE, latestExecution: latest ? summary(latest) : null }];
}

function systemInfo(data: Store): SystemInfo {
  const pending = data.executions.filter(execution => execution.status === 'QUEUED');
  const oldest = pending.map(execution => execution.requestedAt!).sort()[0] ?? null;
  return {
    version: '0.1.0-demo',
    builtAt: null,
    database: { available: true, product: 'PostgreSQL (simulado en el navegador)', version: '17' },
    backlog: {
      pendingRequests: pending.length,
      oldestPendingRequestAt: oldest,
      runningExecutions: data.executions.filter(execution => execution.status === 'RUNNING').length,
    },
    oldestPendingRequestAgeSeconds: oldest ? Math.round((Date.now() - Date.parse(oldest)) / 1000) : null,
    uploads: { maxBytes: MAX_UPLOAD_BYTES, defaultBackOfficeCode: BACK_OFFICE },
  };
}

function createUser(data: Store, request: { username?: string; password?: string; role?: string }) {
  const { username = '', password = '', role = '' } = request ?? {};
  if (!/^[A-Za-z0-9._-]{3,100}$/.test(username)) {
    throw new ApiError(400, 'Username must be 3-100 characters: letters, numbers, dot, underscore or hyphen');
  }
  if (password.length < 12) throw new ApiError(400, 'Password must contain at least 12 characters');
  if (role !== 'ADMIN' && role !== 'VIEWER') throw new ApiError(400, 'Role must be ADMIN or VIEWER');
  if (data.users.some(user => user.username === username)) throw new ApiError(409, 'Username already exists');
  const user = { username, role: role as Role, enabled: true, createdAt: new Date().toISOString(), password };
  data.users.push(user);
  return publicUser(user);
}

function setEnabled(data: Store, username: string, enabled: boolean) {
  const user = requireUser(data, username);
  if (!enabled && user.role === 'ADMIN' && user.enabled && enabledAdmins(data) === 1) {
    throw new ApiError(409, 'Cannot disable the last enabled ADMIN account');
  }
  user.enabled = enabled;
  return publicUser(user);
}

function setRole(data: Store, username: string, role: string) {
  if (role !== 'ADMIN' && role !== 'VIEWER') throw new ApiError(400, 'Role must be ADMIN or VIEWER');
  const user = requireUser(data, username);
  if (role !== 'ADMIN' && user.role === 'ADMIN' && user.enabled && enabledAdmins(data) === 1) {
    throw new ApiError(409, 'Cannot remove the ADMIN role from the last enabled ADMIN');
  }
  user.role = role;
  return publicUser(user);
}

function changePassword(data: Store, username: string, password?: string) {
  if (!password || password.length < 12) throw new ApiError(400, 'Password must contain at least 12 characters');
  requireUser(data, username).password = password;
  return undefined;
}

function createSource(data: Store, request: Partial<Source>): Source {
  const sourceCode = (request.sourceCode ?? '').trim().toUpperCase();
  if (!/^[A-Z0-9_-]{2,30}$/.test(sourceCode)) {
    throw new ApiError(400, "sourceCode must contain 2-30 uppercase letters, numbers, '_' or '-'");
  }
  if (!request.displayName?.trim()) throw new ApiError(400, 'displayName is required and must not exceed 120 characters');
  if (!/^[A-Z]{2}$/.test((request.countryCode ?? '').trim().toUpperCase())) {
    throw new ApiError(400, 'countryCode must be a two-letter ISO country code');
  }
  if ((request.functionalArea ?? '').trim().toUpperCase() !== 'CASH') {
    throw new ApiError(400, 'Only the CASH functional area is supported in this MVP');
  }
  if ((request.fileExtension ?? '').trim().toLowerCase() !== '.csv') {
    throw new ApiError(400, 'Only .csv source files are supported by the current CASH pipeline');
  }
  if (!request.delimiter || request.delimiter.length !== 1 || request.delimiter === '"') {
    throw new ApiError(400, 'delimiter must be one printable character other than a quote');
  }
  if (data.sources.some(source => source.sourceCode === sourceCode)) throw new ApiError(409, 'Source code already exists');
  const source: Source = {
    sourceCode, displayName: request.displayName.trim(), countryCode: request.countryCode!.trim().toUpperCase(),
    functionalArea: 'CASH', formatCode: (request.formatCode ?? 'CSV').trim().toUpperCase(), fileExtension: '.csv',
    delimiter: request.delimiter, hasHeader: request.hasHeader ?? true, enabled: true, createdAt: new Date().toISOString(),
  };
  data.sources.push(source);
  return source;
}

function setSourceEnabled(data: Store, sourceCode: string, enabled: boolean) {
  const source = data.sources.find(candidate => candidate.sourceCode === sourceCode.toUpperCase());
  if (!source) throw new ApiError(404, 'Source not found');
  source.enabled = enabled;
  return { sourceCode: source.sourceCode, enabled };
}

function receipts(data: Store, params: URLSearchParams): Receipt[] {
  const limit = Number(params.get('limit') ?? 25);
  return [...data.receipts].sort((a, b) => b.receivedAt.localeCompare(a.receivedAt)).slice(0, limit);
}

function receive(data: Store, sourceFile?: string): Receipt {
  if (!sourceFile?.trim()) throw new ApiError(400, 'A valid sourceFile is required');
  const existing = data.receipts.find(receipt => receipt.sourceFile === sourceFile.trim());
  if (existing) return existing;
  const execution = data.executions.find(candidate => candidate.sourceFile === sourceFile.trim()
    && candidate.outputFileName !== null);
  if (!execution) throw new ApiError(404, 'No published FRONT output exists for this source file');
  const receipt = receiptFor(execution, new Date());
  data.receipts.push(receipt);
  return receipt;
}

function receiptFile(data: Store, acknowledgementId: string): Blob {
  const receipt = data.receipts.find(candidate => candidate.acknowledgementId === acknowledgementId);
  const execution = receipt && data.executions.find(candidate => candidate.sourceFile === receipt.sourceFile);
  if (!execution) throw new ApiError(404, 'Receipt not found');
  return new Blob([frontCsv(execution)], { type: 'text/csv' });
}

// ---------------------------------------------------------------------------------------
// Simulated asynchronous run

function simulateRun(execution: Execution, result: ValidationResult): void {
  const tick = (ms: number, action: () => void) => setTimeout(action, ms);
  const now = () => new Date().toISOString();
  const step = (id: string) => execution.steps.find(candidate => candidate.stepId === id)!;

  tick(1200, () => {
    execution.status = 'RUNNING';
    execution.startedAt = now();
    runStep(0);
  });

  function runStep(index: number): void {
    const current = step(STEP_IDS[index]);
    current.status = 'RUNNING';
    current.startedAt = now();
    tick(600, () => {
      current.finishedAt = now();
      if (index === 1) {
        execution.accepted = result.accepted;
        execution.rejected = result.rejected;
        execution.totalRecords = result.accepted.length + result.rejected.length;
        execution.validRecords = result.accepted.length;
        execution.rejectedRecords = result.rejected.length;
        if (result.error || result.accepted.length === 0) {
          fail(current, result.error ?? rejectionSummary(result.rejected));
          return;
        }
      }
      current.status = 'SUCCEEDED';
      if (index < STEP_IDS.length - 1) {
        runStep(index + 1);
        return;
      }
      execution.outputFileName = outputFileName(new Date());
      execution.status = result.rejected.length === 0 ? 'SUCCEEDED' : 'PARTIAL_SUCCESS';
      execution.finishedAt = now();
    });
  }

  function fail(current: PersistedStep, message: string): void {
    current.status = 'FAILED';
    current.failureClassification = 'REQUIRES_HUMAN_INTERVENTION';
    current.errorMessage = message;
    execution.steps.filter(candidate => candidate.status === 'NOT_STARTED').forEach(candidate => {
      candidate.status = 'SKIPPED';
      candidate.skipReason = 'A previous step failed';
    });
    execution.status = 'FAILED';
    execution.failedStepId = current.stepId;
    execution.errorMessage = message;
    execution.finishedAt = now();
  }
}

// ---------------------------------------------------------------------------------------
// Seed data

async function seed(): Promise<Store> {
  const hour = 3600 * 1000;
  const now = Date.now();
  const executions: Execution[] = [];
  const offsets = [2 * hour, 5 * hour, 26 * hour, 50 * hour, 74 * hour];
  for (const [index, file] of SAMPLE_FILES.entries()) {
    executions.push(await completedExecution(file.name, file.content, new Date(now - offsets[index])));
  }
  // A duplicate load: same content as the first file under another name, refused in the
  // persist step by the content-hash check of load control.
  const first = executions[0];
  const duplicate = newExecution('cash-bnym-2026-12-01-copia.csv', first.contentSha256, new Date(now - hour));
  finishWith(duplicate, first.accepted, [], new Date(now - hour));
  const persist = duplicate.steps[3];
  persist.status = 'FAILED';
  persist.failureClassification = 'REQUIRES_HUMAN_INTERVENTION';
  persist.errorMessage = `Cash file has already been loaded (same identifier or identical content): ${duplicate.sourceFile}`;
  duplicate.steps[4].status = 'SKIPPED';
  duplicate.steps[4].skipReason = 'A previous step failed';
  duplicate.status = 'FAILED';
  duplicate.failedStepId = 'persist-cash';
  duplicate.errorMessage = persist.errorMessage;
  duplicate.outputFileName = null;
  executions.push(duplicate);
  executions.sort(byRequestedDesc);

  const published = executions.filter(execution => execution.outputFileName !== null);
  const receiptList = published.slice(1).map(execution => receiptFor(execution, new Date(Date.parse(execution.finishedAt!) + 5 * 60 * 1000)));

  const created = new Date(now - 30 * 24 * hour).toISOString();
  return {
    executions,
    users: [
      { username: 'admin', role: 'ADMIN', enabled: true, createdAt: created, password: 'not-used-in-demo' },
      { username: 'analista.cash', role: 'VIEWER', enabled: true, createdAt: created, password: 'not-used-in-demo' },
      { username: 'auditor', role: 'VIEWER', enabled: false, createdAt: created, password: 'not-used-in-demo' },
    ],
    sources: [
      { sourceCode: 'BNYM', displayName: 'BNY Mellon Cash', countryCode: 'US', functionalArea: 'CASH', formatCode: 'CASH_V1', fileExtension: '.csv', delimiter: ',', hasHeader: true, enabled: true, createdAt: created },
      { sourceCode: 'SANT-ES', displayName: 'Santander España Cash', countryCode: 'ES', functionalArea: 'CASH', formatCode: 'CASH_SEMICOLON', fileExtension: '.csv', delimiter: ';', hasHeader: true, enabled: true, createdAt: created },
      { sourceCode: 'LEGACY-FR', displayName: 'Legacy France feed', countryCode: 'FR', functionalArea: 'CASH', formatCode: 'CASH_V0', fileExtension: '.csv', delimiter: ',', hasHeader: false, enabled: false, createdAt: created },
    ],
    receipts: receiptList,
    currentUser: 'demo',
  };
}

async function completedExecution(name: string, content: string, requestedAt: Date): Promise<Execution> {
  const execution = newExecution(name, await sha256Hex(content), requestedAt);
  const result = validateCashCsv(content);
  finishWith(execution, result.accepted, result.rejected, requestedAt);
  if (result.accepted.length === 0) {
    const validate = execution.steps[1];
    validate.status = 'FAILED';
    validate.failureClassification = 'REQUIRES_HUMAN_INTERVENTION';
    validate.errorMessage = rejectionSummary(result.rejected);
    execution.steps.slice(2).forEach(step => { step.status = 'SKIPPED'; step.skipReason = 'A previous step failed'; });
    execution.status = 'FAILED';
    execution.failedStepId = 'validate-cash';
    execution.errorMessage = validate.errorMessage;
    execution.outputFileName = null;
  }
  return execution;
}

function finishWith(execution: Execution, accepted: CashRecord[], rejected: CashRecord[], requestedAt: Date): void {
  let clock = requestedAt.getTime() + 1500;
  execution.startedAt = new Date(clock).toISOString();
  for (const step of execution.steps) {
    step.status = 'SUCCEEDED';
    step.startedAt = new Date(clock).toISOString();
    clock += 150 + Math.round(Math.random() * 400);
    step.finishedAt = new Date(clock).toISOString();
  }
  execution.finishedAt = new Date(clock).toISOString();
  execution.accepted = accepted;
  execution.rejected = rejected;
  execution.totalRecords = accepted.length + rejected.length;
  execution.validRecords = accepted.length;
  execution.rejectedRecords = rejected.length;
  execution.status = rejected.length === 0 ? 'SUCCEEDED' : 'PARTIAL_SUCCESS';
  execution.outputFileName = outputFileName(new Date(clock));
}

function newExecution(fileName: string, contentSha256: string, requestedAt: Date): Execution {
  const stem = fileName.slice(0, -4);
  return {
    executionId: uuid(), pipelineType: 'cash', pipelineId: 'cash-etl', status: 'QUEUED',
    failedStepId: null, errorMessage: null, requestedAt: requestedAt.toISOString(),
    startedAt: null, finishedAt: null,
    sourceFile: `${stem}.${contentSha256.slice(0, 8)}${fileName.slice(-4)}`,
    totalRecords: 0, validRecords: 0, rejectedRecords: 0,
    steps: STEP_IDS.map(stepId => ({ stepId, status: 'NOT_STARTED' })),
    accepted: [], rejected: [], contentSha256, outputFileName: null,
  };
}

function receiptFor(execution: Execution, receivedAt: Date): Receipt {
  return {
    acknowledgementId: `ACK-${execution.executionId.slice(0, 8).toUpperCase()}`,
    sourceFile: execution.sourceFile!,
    backOfficeCode: BACK_OFFICE,
    outputFileName: execution.outputFileName!,
    payloadSha256: execution.contentSha256.split('').reverse().join(''),
    status: 'ACCEPTED',
    recordCount: execution.validRecords,
    acceptedCount: execution.validRecords,
    rejectedCount: 0,
    rejectionReason: null,
    receivedAt: receivedAt.toISOString(),
  };
}

// ---------------------------------------------------------------------------------------
// Helpers

function filtered(data: Store, params: URLSearchParams): Execution[] {
  const status = params.get('status');
  const pipeline = params.get('pipeline');
  const from = params.get('from');
  const to = params.get('to');
  return [...data.executions].sort(byRequestedDesc).filter(execution =>
    (!status || execution.status === status)
    && (!pipeline || execution.pipelineType === pipeline)
    && (!from || execution.requestedAt! >= new Date(from).toISOString())
    && (!to || execution.requestedAt! <= new Date(to).toISOString()));
}

function find(data: Store, id: string): Execution {
  const execution = data.executions.find(candidate => candidate.executionId === id);
  if (!execution) throw new ApiError(404, 'Execution not found');
  return execution;
}

function summary(execution: Execution): ExecutionSummary {
  const { steps: _steps, accepted: _accepted, rejected: _rejected, contentSha256: _hash, outputFileName: _output, ...rest } = execution;
  return { ...rest };
}

function detail(execution: Execution) {
  const { pipelineType: _type, ...rest } = summary(execution);
  return rest;
}

function publicUser(user: UserAccount & { password: string }): UserAccount {
  return { username: user.username, role: user.role, enabled: user.enabled, createdAt: user.createdAt };
}

function requireUser(data: Store, username: string) {
  const user = data.users.find(candidate => candidate.username === username);
  if (!user) throw new ApiError(404, 'User not found');
  return user;
}

function enabledAdmins(data: Store): number {
  return data.users.filter(user => user.role === 'ADMIN' && user.enabled).length;
}

function byRequestedDesc(a: Execution, b: Execution): number {
  return (b.requestedAt ?? '').localeCompare(a.requestedAt ?? '');
}

function rejectionSummary(rejected: CashRecord[]): string {
  const reasons = rejected.slice(0, 3).map(record => `row ${record.sourceRowNumber}: ${record.rejectionReason}`);
  return `Cash validation failed: all ${rejected.length} records were rejected (${reasons.join('; ')}${rejected.length > 3 ? '; …' : ''})`;
}

function frontCsv(execution: Execution): string {
  const rows = execution.accepted.map(record =>
    [record.accountCode, (record.currency ?? '').trim().toUpperCase(), (record.amount ?? '').trim()]
      .map(value => /[",\n]/.test(value ?? '') ? `"${(value ?? '').replace(/"/g, '""')}"` : value ?? '')
      .join(','));
  return ['accountCode,currency,amount', ...rows].join('\n') + '\n';
}

function outputFileName(at: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `newcash_${BACK_OFFICE}_${at.getFullYear()}${pad(at.getMonth() + 1)}${pad(at.getDate())}_`
    + `${pad(at.getHours())}${pad(at.getMinutes())}${pad(at.getSeconds())}.csv`;
}

async function bodyText(body: BodyInit | undefined): Promise<string> {
  if (body === undefined || body === null) return '';
  if (typeof body === 'string') return body;
  if (body instanceof Blob) return await readBlob(body);
  return await new Response(body).text();
}

function readBlob(blob: Blob): Promise<string> {
  // FileReader works in every browser and in jsdom, where Blob.text() may be missing.
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result ?? ''));
    reader.onerror = () => reject(reader.error);
    reader.readAsText(blob);
  });
}

async function sha256Hex(text: string): Promise<string> {
  const bytes = new TextEncoder().encode(text);
  if (globalThis.crypto?.subtle) {
    const digest = await globalThis.crypto.subtle.digest('SHA-256', bytes);
    return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('');
  }
  // Not a real SHA-256: only for insecure contexts without SubtleCrypto (http:// on a LAN IP).
  let hash = 0x811c9dc5;
  for (const byte of bytes) hash = Math.imul(hash ^ byte, 0x01000193) >>> 0;
  return hash.toString(16).padStart(8, '0').repeat(8);
}

function uuid(): string {
  if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID();
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, char => {
    const random = Math.random() * 16 | 0;
    return (char === 'x' ? random : (random & 0x3) | 0x8).toString(16);
  });
}

function decodeBasic(encoded: string): { username: string; password: string } | null {
  try {
    const bytes = Uint8Array.from(atob(encoded), char => char.charCodeAt(0));
    const text = new TextDecoder().decode(bytes);
    const separator = text.indexOf(':');
    return separator < 0 ? null : { username: text.slice(0, separator), password: text.slice(separator + 1) };
  } catch {
    return null;
  }
}

function delay(ms: number): Promise<void> {
  return new Promise(resolve => setTimeout(resolve, ms));
}
