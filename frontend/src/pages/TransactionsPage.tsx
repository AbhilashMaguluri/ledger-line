import { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../context/AuthContext';
import { Card, CardHeader, CardTitle, CardContent } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { TransactionHistoryTable } from '../components/transactions/TransactionHistoryTable';
import { financialApi } from '../api/financialApi';
import type { TransactionHistoryResponse, TransactionType } from '../types/financial';
import { formatAccountNumber } from '../utils/formatters';
import { Receipt, RefreshCw, ShieldCheck } from 'lucide-react';

export function TransactionsPage() {
  const { account } = useAuth();

  const [transactions, setTransactions] = useState<TransactionHistoryResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [activeFilter, setActiveFilter] = useState<TransactionType | 'ALL'>('ALL');
  const [page, setPage] = useState(0);
  const pageSize = 20;

  const fetchTransactions = useCallback(async () => {
    setIsLoading(true);
    setError(null);
    try {
      const data = await financialApi.getMyTransactions({
        page,
        size: pageSize,
        type: activeFilter === 'ALL' ? undefined : activeFilter,
      });
      setTransactions(data || []);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to retrieve transaction history.';
      setError(msg);
    } finally {
      setIsLoading(false);
    }
  }, [page, activeFilter]);

  useEffect(() => {
    fetchTransactions();
  }, [fetchTransactions]);

  const handleFilterChange = (newFilter: TransactionType | 'ALL') => {
    setActiveFilter(newFilter);
    setPage(0); // Reset to first page on filter change
  };

  const handleNextPage = () => {
    setPage((prev) => prev + 1);
  };

  const handlePrevPage = () => {
    setPage((prev) => Math.max(0, prev - 1));
  };

  return (
    <div className="space-y-6 max-w-5xl">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Transaction History & Ledger Feed
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Consolidated journal of all approved deposits, instant withdrawals, and internal transfers for account{' '}
            <strong className="font-mono text-slate-700">{formatAccountNumber(account?.accountNumber)}</strong>.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          onClick={fetchTransactions}
          isLoading={isLoading}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Refresh Ledger
        </Button>
      </div>

      {/* Main Ledger Card */}
      <Card>
        <CardHeader className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-2">
            <Receipt className="w-4 h-4 text-slate-700" />
            <CardTitle>Unified Transaction Ledger</CardTitle>
          </div>
        </CardHeader>
        <CardContent className="p-5">
          <TransactionHistoryTable
            transactions={transactions}
            isLoading={isLoading}
            error={error}
            onRetry={fetchTransactions}
            activeFilter={activeFilter}
            onFilterChange={handleFilterChange}
            page={page}
            pageSize={pageSize}
            onNextPage={handleNextPage}
            onPrevPage={handlePrevPage}
            hasMore={transactions.length === pageSize}
            onRefresh={fetchTransactions}
          />
        </CardContent>
      </Card>

      {/* Audit Invariant Info */}
      <div className="p-4 rounded-lg bg-slate-50 border border-slate-200 flex items-start gap-3 text-xs text-slate-600">
        <ShieldCheck className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
        <div className="leading-relaxed">
          <span className="font-semibold text-slate-800 block text-xs">
            Append-Only Financial Integrity Guarantee
          </span>
          <p className="mt-0.5">
            Every transaction record is backed by an immutable ledger journal entry. Transaction history entries cannot be modified or deleted, ensuring a permanent and verifiable audit trail.
          </p>
        </div>
      </div>
    </div>
  );
}
