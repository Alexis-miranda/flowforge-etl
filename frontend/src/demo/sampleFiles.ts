/**
 * Sample input files of the demo. The first three are the same files that
 * deploy/demo-data loads into the full Docker stack, so re-uploading one of them in the
 * demo shows the duplicate-content check (409).
 */
export const SAMPLE_FILES: { name: string; content: string }[] = [
  { name: 'cash-bnym-2026-12-01.csv', content: `accountCode,adjustmentId,currency,amount
ACC1001,ADJ-1201-01,EUR,1520.75
ACC1002,ADJ-1201-02,USD,980.00
ACC1003,ADJ-1201-03,GBP,245.10
ACC1004,ADJ-1201-04,CHF,12000.00
ACC1005,ADJ-1201-05,EUR,73.40
ACC1006,ADJ-1201-06,JPY,150000
ACC1007,ADJ-1201-07,USD,310.25
ACC1008,ADJ-1201-08,EUR,4999.99
` },
  { name: 'cash-bnym-2026-12-02.csv', content: `accountCode,adjustmentId,currency,amount
ACC2001,ADJ-1202-01,EUR,150.50
ACC2002,ADJ-1202-02,usd,200.00
ACC2003,ADJ-1202-03, GBP ,0
ACC2004,ADJ-1202-04,XYZ,75.00
,ADJ-1202-05,EUR,50.00
ACC2006,,EUR,10.00
ACC2007,ADJ-1202-07,,10.00
ACC2008,ADJ-1202-08,EUR,
ACC2009,ADJ-1202-09,EUR,-5.00
ACC2011,ADJ-1202-11,EUR,abc
"ACC,2012",ADJ-1202-12,JPY,1000
ACC2013,ADJ-1202-13,CHF,0.000001
` },
  { name: 'cash-bnym-2026-12-03.csv', content: `accountCode,adjustmentId,currency,amount
ACC3001,ADJ-1203-01,EUR,820.00
ACC3002,ADJ-1203-02,USD,1325.60
ACC3003,ADJ-1203-03,EUR,15.00
ACC3004,ADJ-1203-04,GBP,640.00
ACC3005,ADJ-1203-05,EUR,not-a-number
ACC3006,ADJ-1203-06,CHF,2100.00
ACC3007,ADJ-1203-07,ZZZ,99.00
ACC3008,ADJ-1203-08,USD,415.30
ACC3009,ADJ-1203-09,EUR,3000.00
ACC3010,ADJ-1203-10,EUR,88.80
` },
  { name: 'cash-bnym-2026-11-28.csv', content: `accountCode,adjustmentId,currency,amount
ACC4001,ADJ-1128-01,EUR,250.00
ACC4002,ADJ-1128-02,USD,1200.00
ACC4003,ADJ-1128-03,GBP,75.25
ACC4004,ADJ-1128-04,EUR,9100.00
ACC4005,ADJ-1128-05,CHF,430.10
ACC4006,ADJ-1128-06,EUR,18.90
` },
  { name: 'cash-bnym-2026-11-30.csv', content: `accountCode,adjustmentId,currency,amount
,ADJ-1130-01,EUR,10.00
ACC5002,,USD,20.00
ACC5003,ADJ-1130-03,XXX1,30.00
ACC5004,ADJ-1130-04,EUR,-40.00
` },
];
