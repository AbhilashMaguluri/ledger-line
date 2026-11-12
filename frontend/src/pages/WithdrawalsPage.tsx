import React, { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../context/AuthContext';
import { financialApi } from '../api/financialApi';
import type { WithdrawalResponse } from '../types/financial';
import { Card, CardHeader, CardTitle, CardContent } from '../components/common/Card';
import { InputField } from '../components/common/InputField';
import { Button } from '../components/common/Button';
import { MoneyDisplay } from '../components/common/MoneyDisplay';
import { StatusBadge } from '../components/common/StatusBadge';
import { AlertBanner } from '../components/common/AlertBanner';
import { EmptyState } from '../components/common/EmptyState';
import { LoadingSpinner } from '../components/common/LoadingSpinner';
import { formatAccountNumber, formatDateTime } from '../utils/formatters';
import {
  ArrowUpCircle,
  Lock,
  CheckCircle2,
  Wallet,
  Clock,
  RefreshCw,
} from 'lucide-react';

export function WithdrawalsPage() {
  const { account, refreshAccount } = useAuth();

  const [amount, setAmount] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isLoadingHistory, setIsLoadingHistory] = useState(true);
  const [withdrawals, setWithdrawals] = useState<WithdrawalResponse[]>([]);
  const [statusMessage, setStatusMessage] = useState<{
    type: 'success' | 'error';
    text: string;
  } | null>(null);

  const currentBalance = account?.balance ?? 0;
  const numericAmount = parseFloat(amount);
  const isOverdraft = !isNaN(numericAmount) && numericAmount > currentBalance;

  const loadWithdrawals = useCallback(async () => {
    setIsLoadingHistory(true);
    try {
      const list = await financialApi.getMyWithdrawals();
      setWithdrawals(list);
    } catch (err: unknown) {
      console.warn('Failed to load withdrawals:', err);
    } finally {
      setIsLoadingHistory(false);
    }
  }, []);

  useEffect(() => {
    loadWithdrawals();
  }, [loadWithdrawals]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setStatusMessage(null);

    if (isNaN(numericAmount) || numericAmount <= 0) {
      setStatusMessage({
        type: 'error',
        text: 'Please enter a valid withdrawal amount greater than ₹0.00.',
      });
      return;
    }

    if (numericAmount > currentBalance) {
      setStatusMessage({
        type: 'error',
        text: `Zero-Overdraft Check: Available balance is ₹${currentBalance.toFixed(2)}, requested ₹${numericAmount.toFixed(2)}.`,
      });
      return;
    }

    if (!account) {
      setStatusMessage({
        type: 'error',
        text: 'Operational account is unavailable.',
      });
      return;
    }

    setIsSubmitting(true);
    try {
      const response = await financialApi.submitWithdrawal({
        accountId: account.id,
        amount: numericAmount,
        currency: 'INR',
      });

      setStatusMessage({
        type: 'success',
        text: `Instant withdrawal of ₹${numericAmount.toFixed(2)} completed successfully (ID: ${response.id.substring(0, 8)}...). Debited atomically under row lock.`,
      });
      setAmount('');
      await Promise.all([refreshAccount(), loadWithdrawals()]);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Withdrawal failed on server.';
      setStatusMessage({ type: 'error', text: msg });
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h1 className="text-xl font-bold text-slate-900 tracking-tight">
          Instant Withdrawal
        </h1>
        <p className="text-xs text-slate-500 mt-0.5">
          Execute an instant withdrawal backed by backend row-level locking (SELECT FOR UPDATE) and zero overdraft protection.
        </p>
      </div>

      {/* Available Balance Banner */}
      <Card className="bg-slate-900 text-white border-slate-800 shadow-sm">
        <CardContent className="p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-lg bg-slate-800 border border-slate-700 flex items-center justify-center text-slate-300">
              <Wallet className="w-5 h-5 text-emerald-400" />
            </div>
            <div>
              <span className="text-xs text-slate-400 block font-medium">Available Ledger Balance</span>
              <div className="flex items-baseline gap-2 mt-0.5">
                <MoneyDisplay amount={currentBalance} size="xl" className="text-white" />
                <span className="text-xs text-slate-400">({formatAccountNumber(account?.accountNumber)})</span>
              </div>
            </div>
          </div>

          <div className="text-xs text-slate-400 bg-slate-800/80 px-3 py-1.5 rounded-md border border-slate-700 font-mono">
            Backend Pessimistic Concurrency
          </div>
        </CardContent>
      </Card>

      {statusMessage && (
        <AlertBanner
          type={statusMessage.type}
          message={statusMessage.text}
          onDismiss={() => setStatusMessage(null)}
        />
      )}

      {/* Withdrawal Form */}
      <Card>
        <CardHeader>
          <div className="flex items-center gap-2">
            <ArrowUpCircle className="w-4 h-4 text-rose-600" />
            <CardTitle>Withdrawal Request</CardTitle>
          </div>
        </CardHeader>
        <CardContent className="p-5">
          <form onSubmit={handleSubmit} className="space-y-4 max-w-xl">
            <InputField
              label="Withdrawal Amount (INR ₹)"
              type="number"
              step="0.01"
              min="0.01"
              max={currentBalance}
              placeholder="e.g. 1000.00"
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              required
              error={
                isOverdraft
                  ? `Amount exceeds available balance (₹${currentBalance.toFixed(2)})`
                  : undefined
              }
              helperText={`Maximum withdrawable: ₹${currentBalance.toFixed(2)}`}
            />

            <div className="p-3 rounded-md bg-slate-50 border border-slate-200/80 text-xs text-slate-600 space-y-1">
              <div className="flex items-center gap-1.5 font-semibold text-slate-800">
                <Lock className="w-3.5 h-3.5 text-slate-600" />
                <span>Pessimistic Row Locking Active:</span>
              </div>
              <p>
                The backend acquires an exclusive row lock on your account row to guarantee that concurrent requests
                cannot cause race conditions or negative balances.
              </p>
            </div>

            <Button
              type="submit"
              variant="destructive"
              disabled={isOverdraft || currentBalance <= 0}
              isLoading={isSubmitting}
              leftIcon={<CheckCircle2 className="w-4 h-4" />}
            >
              Confirm Instant Withdrawal
            </Button>
          </form>
        </CardContent>
      </Card>

      {/* Withdrawal History Table */}
      <Card>
        <CardHeader className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Clock className="w-4 h-4 text-slate-500" />
            <CardTitle>My Withdrawal History</CardTitle>
          </div>
          <Button
            variant="ghost"
            size="sm"
            onClick={loadWithdrawals}
            leftIcon={<RefreshCw className="w-3 h-3" />}
          >
            Refresh
          </Button>
        </CardHeader>
        <CardContent className="p-0">
          {isLoadingHistory ? (
            <div className="p-12 text-center">
              <LoadingSpinner size="md" message="Loading withdrawal history from backend..." />
            </div>
          ) : withdrawals.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<ArrowUpCircle className="w-6 h-6 text-slate-400" />}
                title="No Withdrawals Recorded"
                description="You have not executed any withdrawals from this account."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 border-b border-slate-100 text-slate-500 uppercase tracking-wider font-semibold">
                  <tr>
                    <th className="py-2.5 px-4">Withdrawal ID</th>
                    <th className="py-2.5 px-4">Account Number</th>
                    <th className="py-2.5 px-4">Amount</th>
                    <th className="py-2.5 px-4">Status</th>
                    <th className="py-2.5 px-4 text-right">Processed At</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {withdrawals.map((w) => (
                    <tr key={w.id} className="hover:bg-slate-50/50 transition-colors">
                      <td className="py-3 px-4 font-mono text-[11px] text-slate-600">
                        {w.id.substring(0, 8)}...
                      </td>
                      <td className="py-3 px-4 font-mono text-slate-800">
                        {w.accountNumber}
                      </td>
                      <td className="py-3 px-4 font-semibold text-rose-700">
                        <MoneyDisplay amount={w.amount} type="debit" showSign />
                      </td>
                      <td className="py-3 px-4">
                        <StatusBadge status={w.status} size="sm" />
                      </td>
                      <td className="py-3 px-4 text-right text-slate-400 font-tabular whitespace-nowrap">
                        {formatDateTime(w.createdAt)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
