import { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../context/AuthContext';
import { Card, CardHeader, CardTitle, CardContent } from '../components/common/Card';
import { Button } from '../components/common/Button';
import { StatusBadge } from '../components/common/StatusBadge';
import { MoneyDisplay } from '../components/common/MoneyDisplay';
import { TransactionHistoryTable } from '../components/transactions/TransactionHistoryTable';
import { financialApi } from '../api/financialApi';
import type { TransactionHistoryResponse } from '../types/financial';
import { formatAccountNumber } from '../utils/formatters';
import {
  CreditCard,
  Copy,
  Check,
  ShieldCheck,
  UserCheck,
  RefreshCw,
  Receipt,
} from 'lucide-react';

export function AccountPage() {
  const { user, account, refreshAccount } = useAuth();
  const [copied, setCopied] = useState(false);
  const [copiedUuid, setCopiedUuid] = useState(false);
  const [isRefreshing, setIsRefreshing] = useState(false);

  // Account specific transactions
  const [accountTx, setAccountTx] = useState<TransactionHistoryResponse[]>([]);
  const [isTxLoading, setIsTxLoading] = useState(true);
  const [txError, setTxError] = useState<string | null>(null);

  const fetchAccountTransactions = useCallback(async () => {
    if (!account?.id) return;
    setIsTxLoading(true);
    setTxError(null);
    try {
      const data = await financialApi.getAccountTransactions(account.id, {
        page: 0,
        size: 5,
      });
      setAccountTx(data || []);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to retrieve account transactions.';
      setTxError(msg);
    } finally {
      setIsTxLoading(false);
    }
  }, [account?.id]);

  useEffect(() => {
    fetchAccountTransactions();
  }, [fetchAccountTransactions]);

  const handleCopyAcc = () => {
    if (account?.accountNumber) {
      navigator.clipboard.writeText(account.accountNumber);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    }
  };

  const handleCopyUuid = () => {
    if (account?.id) {
      navigator.clipboard.writeText(account.id);
      setCopiedUuid(true);
      setTimeout(() => setCopiedUuid(false), 2000);
    }
  };

  const handleRefresh = async () => {
    setIsRefreshing(true);
    await Promise.all([refreshAccount(), fetchAccountTransactions()]);
    setIsRefreshing(false);
  };

  return (
    <div className="space-y-6 max-w-4xl">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Account Specifications
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Detailed ledger metadata, ownership status, and system identification.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          onClick={handleRefresh}
          isLoading={isRefreshing}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Refresh Specifications
        </Button>
      </div>

      {/* Ownership Verification Banner */}
      <div className="p-4 rounded-lg bg-emerald-50 border border-emerald-200/80 flex items-start gap-3 text-xs text-emerald-900">
        <ShieldCheck className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
        <div className="leading-relaxed">
          <span className="font-semibold block text-sm text-emerald-950">
            Ownership Verified & Cryptographically Bound
          </span>
          <p className="mt-0.5 text-emerald-800">
            This account is registered to user ID <strong className="font-mono text-emerald-950">{user?.id}</strong>.
            All debit operations require valid JWT authentication matching the verified account owner.
          </p>
        </div>
      </div>

      {/* Account Details Card */}
      <Card>
        <CardHeader>
          <div className="flex items-center gap-2">
            <CreditCard className="w-4 h-4 text-slate-500" />
            <CardTitle>Account Details</CardTitle>
          </div>
          {account && <StatusBadge status={account.status} />}
        </CardHeader>
        <CardContent className="divide-y divide-slate-100 p-0 text-xs">
          <div className="py-3 px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-1">
            <span className="text-slate-500 font-medium">Account Number</span>
            <div className="flex items-center gap-2 font-tabular font-semibold text-slate-900">
              <span>{formatAccountNumber(account?.accountNumber)}</span>
              <button
                type="button"
                onClick={handleCopyAcc}
                className="p-1 text-slate-400 hover:text-slate-700 cursor-pointer"
                title="Copy account number"
              >
                {copied ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
              </button>
            </div>
          </div>

          <div className="py-3 px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-1">
            <span className="text-slate-500 font-medium">Internal System UUID</span>
            <div className="flex items-center gap-2 font-mono text-[11px] text-slate-700">
              <span>{account?.id || '—'}</span>
              <button
                type="button"
                onClick={handleCopyUuid}
                className="p-1 text-slate-400 hover:text-slate-700 cursor-pointer"
                title="Copy account UUID"
              >
                {copiedUuid ? <Check className="w-3.5 h-3.5 text-emerald-600" /> : <Copy className="w-3.5 h-3.5" />}
              </button>
            </div>
          </div>

          <div className="py-3 px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-1">
            <span className="text-slate-500 font-medium">Account Classification</span>
            <span className="font-semibold text-slate-800">PRIMARY OPERATIONAL</span>
          </div>

          <div className="py-3 px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-1">
            <span className="text-slate-500 font-medium">Settled Ledger Balance</span>
            <MoneyDisplay amount={account?.balance ?? 0} size="lg" className="font-bold text-slate-900" />
          </div>

          <div className="py-3 px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-1">
            <span className="text-slate-500 font-medium">Settlement Currency</span>
            <span className="font-semibold text-slate-800 font-mono">INR (Indian Rupee, ₹)</span>
          </div>

          <div className="py-3 px-5 flex flex-col sm:flex-row sm:items-center justify-between gap-1">
            <span className="text-slate-500 font-medium">Account Holder</span>
            <div className="flex items-center gap-1.5 font-medium text-slate-900">
              <UserCheck className="w-3.5 h-3.5 text-slate-500" />
              <span>{user?.fullName} ({user?.email})</span>
            </div>
          </div>
        </CardContent>
      </Card>

      {/* Account Specific Recent Transactions Card */}
      <Card>
        <CardHeader className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Receipt className="w-4 h-4 text-slate-700" />
            <CardTitle>Account Ledger Entries (Endpoint: /api/accounts/{'{id}'}/transactions)</CardTitle>
          </div>
        </CardHeader>
        <CardContent className="p-5">
          <TransactionHistoryTable
            transactions={accountTx}
            isLoading={isTxLoading}
            error={txError}
            onRetry={fetchAccountTransactions}
            compact
          />
        </CardContent>
      </Card>
    </div>
  );
}
