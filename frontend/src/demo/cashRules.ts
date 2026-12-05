import type { CashRecord } from '../api/types';

/**
 * Browser copy of the Cash validation rules (flowforge-cash CashValidator), used only by
 * the simulated upload of the demo. The real rules run in the Java worker; keep the
 * messages identical so the demo shows what the real pipeline would say.
 */

const FALLBACK_CURRENCIES = [
  'AED', 'AUD', 'BRL', 'CAD', 'CHF', 'CLP', 'CNY', 'COP', 'CZK', 'DKK', 'EUR', 'GBP', 'HKD',
  'HUF', 'IDR', 'ILS', 'INR', 'JPY', 'KRW', 'MXN', 'NOK', 'NZD', 'PEN', 'PLN', 'RON', 'SAR',
  'SEK', 'SGD', 'THB', 'TRY', 'TWD', 'USD', 'ZAR',
];

function isoCurrencies(): Set<string> {
  const intl = Intl as unknown as { supportedValuesOf?: (key: string) => string[] };
  try {
    const codes = intl.supportedValuesOf?.('currency');
    if (codes && codes.length > 0) return new Set(codes);
  } catch {
    // Older browsers: fall through to the short list.
  }
  return new Set(FALLBACK_CURRENCIES);
}

const CURRENCIES = isoCurrencies();
const DECIMAL = /^[+-]?(\d+(\.\d*)?|\.\d+)([eE][+-]?\d+)?$/;

export function rejectionReason(row: Record<string, string | undefined>): string | null {
  const { accountCode, adjustmentId, currency, amount } = row;
  if (!accountCode || !accountCode.trim()) return 'Missing accountCode';
  if (!adjustmentId || !adjustmentId.trim()) return 'Missing adjustmentId';
  if (!currency || !currency.trim()) return 'Missing currency';
  if (!CURRENCIES.has(currency.trim().toUpperCase())) return `Unsupported currency: ${currency}`;
  if (!amount || !amount.trim()) return 'Missing amount';
  if (!DECIMAL.test(amount.trim())) return `Invalid amount: ${amount}`;
  if (Number(amount.trim()) < 0) return `Amount must be zero or positive: ${amount}`;
  return null;
}

/** Minimal RFC 4180 parser: quoted fields, doubled quotes, CRLF or LF line endings. */
export function parseCsv(text: string, delimiter = ','): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const char = text[i];
    if (quoted) {
      if (char === '"' && text[i + 1] === '"') { field += '"'; i++; }
      else if (char === '"') quoted = false;
      else field += char;
    } else if (char === '"') quoted = true;
    else if (char === delimiter) { row.push(field); field = ''; }
    else if (char === '\n' || char === '\r') {
      if (char === '\r' && text[i + 1] === '\n') i++;
      row.push(field); field = '';
      if (row.some(value => value !== '')) rows.push(row);
      row = [];
    } else field += char;
  }
  row.push(field);
  if (row.some(value => value !== '')) rows.push(row);
  return rows;
}

const REQUIRED_HEADERS = ['accountCode', 'adjustmentId', 'currency', 'amount'];

export type ValidationResult = { accepted: CashRecord[]; rejected: CashRecord[]; error?: string };

/** Without a header row the columns are taken in the standard order. */
export function validateCashCsv(text: string, delimiter = ',', hasHeader = true): ValidationResult {
  const parsed = parseCsv(text.replace(/^\uFEFF/, ''), delimiter);
  const [header, ...lines] = hasHeader ? parsed : [REQUIRED_HEADERS, ...parsed];
  if (!header) return { accepted: [], rejected: [], error: 'Cash validation failed: input contains no data records' };
  const missing = REQUIRED_HEADERS.filter(name => !header.includes(name));
  if (missing.length > 0) {
    return { accepted: [], rejected: [], error: `Missing required CSV headers: ${missing.join(', ')}` };
  }
  const rawLines = text.replace(/^\uFEFF/, '').split(/\r?\n/).filter(line => line.trim() !== '').slice(hasHeader ? 1 : 0);
  const accepted: CashRecord[] = [];
  const rejected: CashRecord[] = [];
  lines.forEach((values, index) => {
    const row = Object.fromEntries(header.map((name, column) => [name, values[column]]));
    const reason = rejectionReason(row);
    const record: CashRecord = {
      sourceRowNumber: index + 2,
      accountCode: row.accountCode ?? null,
      adjustmentId: row.adjustmentId ?? null,
      currency: row.currency ?? null,
      amount: row.amount ?? null,
      rawRecord: rawLines[index] ?? values.join(delimiter),
      processingStatus: reason ? 'REJECTED' : 'ACCEPTED',
      rejectionReason: reason,
    };
    (reason ? rejected : accepted).push(record);
  });
  if (accepted.length + rejected.length === 0) {
    return { accepted, rejected, error: 'Cash validation failed: input contains no data records' };
  }
  return { accepted, rejected };
}
