import api from './axios';
import type { Transaction, Budget } from '../types';
import { summarize } from './summary';

export type { MonthlySummary, CategorySpending } from './summary';

export async function fetchDashboardData(month: number, year: number) {
  const [transactionsRes, budgetsRes] = await Promise.all([
    api.get<Transaction[]>('/transactions'),
    api.get<Budget[]>(`/budgets?month=${month}&year=${year}`),
  ]);

  return { ...summarize(transactionsRes.data, month, year), budgets: budgetsRes.data };
}
