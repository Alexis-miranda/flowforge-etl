import { describe, expect, it } from 'vitest';
import { criteriaFromParams } from './HistoryPage';
import { rejectedRowsCsv } from './ExecutionResultsPage';

describe('history filters', () => {
  it('turns local calendar days into an inclusive range', () => {
    const criteria = criteriaFromParams(new URLSearchParams('status=FAILED&from=2026-03-01&to=2026-03-01&page=2'));
    expect(criteria.status).toBe('FAILED');
    expect(criteria.page).toBe(2);
    expect(criteria.size).toBe(20);
    expect(new Date(criteria.from!).getTime()).toBe(new Date('2026-03-01T00:00:00').getTime());
    expect(new Date(criteria.to!).getTime()).toBe(new Date('2026-03-02T00:00:00').getTime());
  });

  it('ignores missing or invalid values', () => {
    expect(criteriaFromParams(new URLSearchParams('page=-3&from=nope'))).toEqual({
      status: undefined, pipeline: undefined, from: undefined, to: undefined, page: 0, size: 20,
    });
  });
});

describe('rejected rows export', () => {
  it('quotes fields that contain commas, quotes or line breaks', () => {
    const csv = rejectedRowsCsv([{
      sourceRowNumber: 3, accountCode: 'A1', adjustmentId: null, currency: 'EUR', amount: '-1',
      rawRecord: 'A1,,EUR,-1', rejectionReason: 'Amount must be zero or positive, got "-1"',
    }]);
    expect(csv).toBe('sourceRowNumber,accountCode,adjustmentId,currency,amount,rejectionReason,rawRecord\n'
      + '3,A1,,EUR,-1,"Amount must be zero or positive, got ""-1""","A1,,EUR,-1"\n');
  });
});
