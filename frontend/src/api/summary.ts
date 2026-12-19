import type { Transaction } from '../types';
import { yearMonthOf } from '../lib/dates';

export interface MonthlySummary {
  month: number;
  year: number;
  totalIncome: number;
  totalExpenses: number;
  net: number;
}

export interface CategorySpending {
  categoryName: string;
  color: string;
  amount: number;
}

function inMonth(tx: Transaction, year: number, month: number): boolean {
  const ym = yearMonthOf(tx.date);
  return ym.year === year && ym.month === month;
}

function total(transactions: Transaction[], type: Transaction['type']): number {
  return transactions
    .filter(tx => tx.type === type)
    .reduce((sum, tx) => sum + Number(tx.amount), 0);
}

/**
 * Everything the dashboard shows for one month, computed from the user's transactions:
 * the month's totals, the last six months for the bar chart (oldest first), and expense
 * totals per category for the pie chart.
 */
export function summarize(transactions: Transaction[], month: number, year: number) {
  const monthlyTransactions = transactions.filter(tx => inMonth(tx, year, month));
  const totalIncome = total(monthlyTransactions, 'INCOME');
  const totalExpenses = total(monthlyTransactions, 'EXPENSE');

  const barData: MonthlySummary[] = [];
  for (let i = 5; i >= 0; i--) {
    const d = new Date(year, month - 1 - i, 1);
    const m = d.getMonth() + 1;
    const y = d.getFullYear();
    const filtered = transactions.filter(tx => inMonth(tx, y, m));
    const income = total(filtered, 'INCOME');
    const expenses = total(filtered, 'EXPENSE');
    barData.push({ month: m, year: y, totalIncome: income, totalExpenses: expenses, net: income - expenses });
  }

  const categoryMap = new Map<string, CategorySpending>();
  monthlyTransactions
    .filter(tx => tx.type === 'EXPENSE' && tx.category)
    .forEach(tx => {
      const key = tx.category!.name;
      const existing = categoryMap.get(key);
      if (existing) {
        existing.amount += Number(tx.amount);
      } else {
        categoryMap.set(key, { categoryName: key, color: tx.category!.color, amount: Number(tx.amount) });
      }
    });
  const pieData = Array.from(categoryMap.values());

  return { totalIncome, totalExpenses, net: totalIncome - totalExpenses, barData, pieData, monthlyTransactions };
}
