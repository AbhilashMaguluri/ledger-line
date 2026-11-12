import { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { Card, CardHeader, CardTitle, CardContent } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { MoneyDisplay } from '../components/common/MoneyDisplay';
import { StatusBadge } from '../components/common/StatusBadge';
import { TransactionHistoryTable } from '../components/transactions/TransactionHistoryTable';
import { financialApi } from '../api/financialApi';
import type { TransactionHistoryResponse, TransactionType } from '../types/financial';
import { formatAccountNumber } from '../utils/formatters';
import {
  ArrowDownCircle,
  ArrowUpCircle,
  ArrowLeftRight,
  Copy,
  Check,
  RefreshCw,
  Clock,
  ShieldCheck,
  ArrowRight,
} from 'lucide-react';

export function DashboardPage() {
  const { user, account, refreshAccount } = useAuth();
  const [copied, setCopied] = useState(false);
  const [isRefreshing, setIsRefreshing] = useState(false);

  // Recent transactions feed
  const [recentTransactions, setRecentTransactions] = useState<TransactionHistoryResponse[]>([]);
  const [isTxLoading, setIsTxLoading] = useState(true);
  const [txError, setTxError] = useState<string | null>(null);
  const [activeFilter, setActiveFilter] = useState<TransactionType | 'ALL'>('ALL');

  const fetchRecentTransactions = useCallback(async () => {
    setIsTxLoading(true);
    setTxError(null);
    try {
      const data = await financialApi.getMyTransactions({
        page: 0,
        size: 8,
        type: activeFilter === 'ALL' ? undefined : activeFilter,
      });
      setRecentTransactions(data || []);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to retrieve recent transactions.';
      setTxError(msg);
    } finally {
      setIsTxLoading(false);
    }
  }, [activeFilter]);

  useEffect(() => {
    fetchRecentTransactions();
  }, [fetchRecentTransactions]);

  const handleManualRefresh = async () => {
    setIsRefreshing(true);
    await Promise.all([refreshAccount(), fetchRecentTransactions()]);
    setIsRefreshing(false);
  };

  const handleCopyAcc = () => {
    if (account?.accountNumber) {
      navigator.clipboard.writeText(account.accountNumber);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    }
  };

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Account Dashboard
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Welcome back, {user?.fullName}. Here is your active ledger summary.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          onClick={handleManualRefresh}
          isLoading={isRefreshing}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Refresh Balance & Feed
        </Button>
      </div>

      {/* Primary Account Balance Card */}
      <Card className="bg-gradient-to-br from-white to-slate-50/80 border-slate-200 shadow-xs">
        <CardContent className="p-6">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
            <div className="space-y-2">
              <div className="flex items-center gap-2">
                <span className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                  Primary Operational Balance
                </span>
                {account && <StatusBadge status={account.status} size="sm" />}
              </div>

              <div className="flex items-baseline gap-3">
                <MoneyDisplay
                  amount={account?.balance ?? 0}
                  size="2xl"
                  className="text-slate-900"
                />
                <span className="text-xs font-semibold text-slate-400 uppercase">
                  {account?.currency || 'INR'}
                </span>
              </div>

              <div className="flex items-center gap-2 pt-1 text-xs text-slate-600">
                <span>Account Number:</span>
                <span className="font-tabular font-medium text-slate-800 bg-slate-100 px-2 py-0.5 rounded border border-slate-200">
                  {formatAccountNumber(account?.accountNumber)}
                </span>
                <button
                  type="button"
                  onClick={handleCopyAcc}
                  className="p-1 text-slate-400 hover:text-slate-700 transition-colors cursor-pointer"
                  title="Copy account number"
                  aria-label="Copy account number"
                >
                  {copied ? (
                    <Check className="w-3.5 h-3.5 text-emerald-600" />
                  ) : (
                    <Copy className="w-3.5 h-3.5" />
                  )}
                </button>
              </div>
            </div>

            {/* Quick Financial Actions */}
            <div className="flex flex-wrap sm:flex-nowrap gap-2.5">
              <Link to="/app/deposits" className="flex-1 sm:flex-none">
                <Button
                  variant="outline"
                  className="w-full h-11 px-4 gap-2 border-slate-300 hover:bg-emerald-50 hover:border-emerald-300 hover:text-emerald-800"
                  leftIcon={<ArrowDownCircle className="w-4 h-4 text-emerald-600" />}
                >
                  Request Deposit
                </Button>
              </Link>

              <Link to="/app/withdrawals" className="flex-1 sm:flex-none">
                <Button
                  variant="outline"
                  className="w-full h-11 px-4 gap-2 border-slate-300 hover:bg-rose-50 hover:border-rose-300 hover:text-rose-800"
                  leftIcon={<ArrowUpCircle className="w-4 h-4 text-rose-600" />}
                >
                  Instant Withdrawal
                </Button>
              </Link>

              <Link to="/app/transfers" className="flex-1 sm:flex-none">
                <Button
                  variant="outline"
                  className="w-full h-11 px-4 gap-2 border-slate-300 hover:bg-blue-50 hover:border-blue-300 hover:text-blue-800"
                  leftIcon={<ArrowLeftRight className="w-4 h-4 text-blue-600" />}
                >
                  Transfer Money
                </Button>
              </Link>
            </div>
          </div>
        </CardContent>
      </Card>

      {/* 2-Column Section: Live Activity Feed & System Safeguards */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Live Activity Feed */}
        <div className="lg:col-span-2">
          <Card>
            <CardHeader className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div className="flex items-center gap-2">
                <Clock className="w-4 h-4 text-slate-700" />
                <CardTitle>Recent Financial Activity</CardTitle>
              </div>

              <Link
                to="/app/transactions"
                className="inline-flex items-center gap-1 text-xs font-semibold text-slate-700 hover:text-slate-900 transition-colors"
              >
                <span>Full Ledger Feed</span>
                <ArrowRight className="w-3.5 h-3.5" />
              </Link>
            </CardHeader>
            <CardContent className="p-5">
              <TransactionHistoryTable
                transactions={recentTransactions}
                isLoading={isTxLoading}
                error={txError}
                onRetry={fetchRecentTransactions}
                activeFilter={activeFilter}
                onFilterChange={setActiveFilter}
                compact
              />
            </CardContent>
          </Card>
        </div>

        {/* Financial Rigour & Compliance Card */}
        <div className="space-y-6">
          <Card>
            <CardHeader>
              <div className="flex items-center gap-2">
                <ShieldCheck className="w-4 h-4 text-emerald-600" />
                <CardTitle>Live System Safeguards</CardTitle>
              </div>
            </CardHeader>
            <CardContent className="space-y-3.5 text-xs text-slate-600 leading-relaxed">
              <div className="p-3 bg-slate-50 border border-slate-200/80 rounded-md">
                <span className="font-semibold text-slate-800 block mb-1">
                  Pessimistic Row Locking
                </span>
                Every transfer and withdrawal locks accounts in deterministic order (`SELECT ... FOR UPDATE`) to prevent concurrent race conditions.
              </div>

              <div className="p-3 bg-slate-50 border border-slate-200/80 rounded-md">
                <span className="font-semibold text-slate-800 block mb-1">
                  Double-Entry Posting
                </span>
                Approved deposits, withdrawals, and transfers atomically post balanced debit and credit ledger journal entries.
              </div>

              <div className="p-3 bg-slate-50 border border-slate-200/80 rounded-md">
                <span className="font-semibold text-slate-800 block mb-1">
                  Zero Overdraft Guarantee
                </span>
                Withdrawals and transfers exceeding available balance are rejected at the database level by transactional invariants.
              </div>

              <div className="p-3 bg-slate-50 border border-slate-200/80 rounded-md">
                <span className="font-semibold text-slate-800 block mb-1">
                  RFC4122 Idempotency
                </span>
                Transfers carry unique client-side UUID keys, ensuring safe retries without duplicate debits or unrecorded money movement.
              </div>
            </CardContent>
          </Card>
        </div>
      </div>
    </div>
  );
}
