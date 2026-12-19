import { describe, expect, it } from 'vitest';
import { summarize } from './summary';
import type { Transaction } from '../types';

const food = { id: 1, name: 'Food', color: '#ff0000' };
const rent = { id: 2, name: 'Rent', color: '#00ff00' };

let nextId = 1;
function tx(date: string, type: Transaction['type'], amount: number, category?: typeof food): Transaction {
  return { id: nextId++, date, type, amount, category };
}

describe('summarize', () => {
  const transactions: Transaction[] = [
    tx('2026-03-01', 'INCOME', 3000),
    tx('2026-03-01', 'EXPENSE', 40.5, food),
    tx('2026-03-15', 'EXPENSE', 9.5, food),
    tx('2026-03-31', 'EXPENSE', 1200, rent),
    tx('2026-03-20', 'EXPENSE', 25), // no category
    tx('2026-02-28', 'EXPENSE', 999, food),
    tx('2025-10-10', 'INCOME', 100),
    tx('2025-09-30', 'INCOME', 5000), // outside the six-month window
  ];

  it('totals only the selected month, first and last day included', () => {
    const s = summarize(transactions, 3, 2026);
    expect(s.totalIncome).toBe(3000);
    expect(s.totalExpenses).toBe(1275);
    expect(s.net).toBe(1725);
    expect(s.monthlyTransactions).toHaveLength(5);
  });

  it('builds six months for the bar chart, oldest first, across the year boundary', () => {
    const s = summarize(transactions, 3, 2026);
    expect(s.barData.map(b => `${b.year}-${b.month}`)).toEqual([
      '2025-10', '2025-11', '2025-12', '2026-1', '2026-2', '2026-3',
    ]);
    expect(s.barData[0].totalIncome).toBe(100);
    expect(s.barData[4].totalExpenses).toBe(999);
    expect(s.barData[5].net).toBe(1725);
  });

  it('groups the month\'s expenses by category and skips uncategorised ones', () => {
    const s = summarize(transactions, 3, 2026);
    expect(s.pieData).toEqual([
      { categoryName: 'Food', color: '#ff0000', amount: 50 },
      { categoryName: 'Rent', color: '#00ff00', amount: 1200 },
    ]);
  });

  it('accepts amounts that arrive as strings from the API', () => {
    const fromApi = [{ ...tx('2026-03-05', 'EXPENSE', 0, food), amount: '12.25' as unknown as number }];
    expect(summarize(fromApi, 3, 2026).totalExpenses).toBe(12.25);
  });

  it('returns zeros for a month with no transactions', () => {
    const s = summarize(transactions, 7, 2026);
    expect(s.totalIncome).toBe(0);
    expect(s.totalExpenses).toBe(0);
    expect(s.pieData).toEqual([]);
  });
});
