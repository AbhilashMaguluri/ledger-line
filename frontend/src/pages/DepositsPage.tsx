import React, { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../context/AuthContext';
import { financialApi } from '../api/financialApi';
import type { DepositResponse } from '../types/financial';
import { Card, CardHeader, CardTitle, CardContent } from '../components/common/Card';
import { InputField } from '../components/common/InputField';
import { Button } from '../components/common/Button';
import { StatusBadge } from '../components/common/StatusBadge';
import { MoneyDisplay } from '../components/common/MoneyDisplay';
import { AlertBanner } from '../components/common/AlertBanner';
import { EmptyState } from '../components/common/EmptyState';
import { LoadingSpinner } from '../components/common/LoadingSpinner';
import { formatDateTime } from '../utils/formatters';
import {
  ArrowDownCircle,
  Clock,
  Info,
  CheckCircle2,
  RefreshCw,
} from 'lucide-react';

export function DepositsPage() {
  const { account, refreshAccount } = useAuth();

  const [amount, setAmount] = useState('');
  const [externalReference, setExternalReference] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isLoadingList, setIsLoadingList] = useState(true);
  const [deposits, setDeposits] = useState<DepositResponse[]>([]);
  const [statusMessage, setStatusMessage] = useState<{
    type: 'success' | 'error';
    text: string;
  } | null>(null);

  const loadDeposits = useCallback(async () => {
    setIsLoadingList(true);
    try {
      const list = await financialApi.getMyDeposits();
      setDeposits(list);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to retrieve deposit history.';
      setStatusMessage({ type: 'error', text: msg });
    } finally {
      setIsLoadingList(false);
    }
  }, []);

  useEffect(() => {
    loadDeposits();
  }, [loadDeposits]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setStatusMessage(null);

    const numericAmount = parseFloat(amount);
    if (isNaN(numericAmount) || numericAmount <= 0) {
      setStatusMessage({
        type: 'error',
        text: 'Please enter a valid deposit amount greater than ₹0.00.',
      });
      return;
    }

    if (!account) {
      setStatusMessage({
        type: 'error',
        text: 'Operational account is not available.',
      });
      return;
    }

    setIsSubmitting(true);
    try {
      const response = await financialApi.submitDeposit({
        accountId: account.id,
        amount: numericAmount,
        currency: 'INR',
        externalReference: externalReference.trim() || undefined,
      });

      setStatusMessage({
        type: 'success',
        text: `Deposit request of ₹${numericAmount.toFixed(2)} submitted successfully (ID: ${response.id.substring(0, 8)}...). Status: PENDING review by administrator.`,
      });
      setAmount('');
      setExternalReference('');
      await loadDeposits();
      await refreshAccount();
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Deposit submission failed.';
      setStatusMessage({ type: 'error', text: msg });
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="space-y-6 max-w-5xl">
      <div>
        <h1 className="text-xl font-bold text-slate-900 tracking-tight">
          Simulated Deposit Requests
        </h1>
        <p className="text-xs text-slate-500 mt-0.5">
          Submit deposit requests to be credited to your operational ledger upon administrative verification.
        </p>
      </div>

      {/* Scope Disclaimer Banner */}
      <div className="p-4 rounded-lg bg-sky-50 border border-sky-200/80 flex items-start gap-3 text-xs text-sky-900">
        <Info className="w-4 h-4 text-sky-600 shrink-0 mt-0.5" />
        <div className="leading-relaxed">
          <span className="font-semibold block text-sky-950">
            Simulated Transaction Scope (No Payment Gateway)
          </span>
          <p className="mt-0.5 text-sky-800">
            In accordance with challenge specifications, deposits in LedgerLine are simulated.
            Submissions are persisted to PostgreSQL in a <code className="font-mono text-sky-950">PENDING</code> state.
            Once approved by an administrator, funds are atomically credited against the system settlement account.
          </p>
        </div>
      </div>

      {statusMessage && (
        <AlertBanner
          type={statusMessage.type}
          message={statusMessage.text}
          onDismiss={() => setStatusMessage(null)}
        />
      )}

      {/* Deposit Submission Form */}
      <Card>
        <CardHeader>
          <div className="flex items-center gap-2">
            <ArrowDownCircle className="w-4 h-4 text-emerald-600" />
            <CardTitle>Submit New Deposit Request</CardTitle>
          </div>
        </CardHeader>
        <CardContent className="p-5">
          <form onSubmit={handleSubmit} className="space-y-4 max-w-xl">
            <InputField
              label="Deposit Amount (INR ₹)"
              type="number"
              step="0.01"
              min="0.01"
              placeholder="e.g. 5000.00"
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
              required
              helperText="Minimum deposit amount is ₹0.01"
            />

            <InputField
              label="External Reference / Deposit Slip Identifier (Optional)"
              type="text"
              placeholder="e.g. SLIP-2026-98421, UPI-REF-4421"
              value={externalReference}
              onChange={(e) => setExternalReference(e.target.value)}
              maxLength={128}
              helperText="External tracking identifier or reference slip number (max 128 characters)."
            />

            <Button
              type="submit"
              isLoading={isSubmitting}
              leftIcon={<CheckCircle2 className="w-4 h-4" />}
            >
              Submit for Admin Review
            </Button>
          </form>
        </CardContent>
      </Card>

      {/* Deposit Requests History Table */}
      <Card>
        <CardHeader className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Clock className="w-4 h-4 text-slate-500" />
            <CardTitle>My Deposit Requests</CardTitle>
          </div>
          <Button
            variant="ghost"
            size="sm"
            onClick={loadDeposits}
            leftIcon={<RefreshCw className="w-3 h-3" />}
          >
            Refresh
          </Button>
        </CardHeader>
        <CardContent className="p-0">
          {isLoadingList ? (
            <div className="p-12 text-center">
              <LoadingSpinner size="md" message="Loading deposit requests from backend..." />
            </div>
          ) : deposits.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<ArrowDownCircle className="w-6 h-6 text-slate-400" />}
                title="No Deposit Requests Found"
                description="You have not submitted any deposit requests yet. Use the form above to submit your first request."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 border-b border-slate-100 text-slate-500 uppercase tracking-wider font-semibold">
                  <tr>
                    <th className="py-2.5 px-4">Request ID</th>
                    <th className="py-2.5 px-4">Amount</th>
                    <th className="py-2.5 px-4">External Reference</th>
                    <th className="py-2.5 px-4">Status</th>
                    <th className="py-2.5 px-4">Admin Feedback / Notes</th>
                    <th className="py-2.5 px-4 text-right">Submitted</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {deposits.map((dep) => (
                    <tr key={dep.id} className="hover:bg-slate-50/50 transition-colors">
                      <td className="py-3 px-4 font-mono text-[11px] text-slate-600">
                        {dep.id.substring(0, 8)}...
                      </td>
                      <td className="py-3 px-4 font-semibold text-slate-900">
                        <MoneyDisplay amount={dep.amount} type="credit" />
                      </td>
                      <td className="py-3 px-4 font-mono text-slate-700">
                        {dep.externalReference || '—'}
                      </td>
                      <td className="py-3 px-4">
                        <StatusBadge status={dep.status} size="sm" />
                      </td>
                      <td className="py-3 px-4 text-slate-600">
                        {dep.rejectionReason ? (
                          <span className="text-rose-700 italic">Rejection Reason: {dep.rejectionReason}</span>
                        ) : dep.status === 'APPROVED' ? (
                          <span className="text-emerald-700 font-medium">Approved & Credited</span>
                        ) : (
                          <span className="text-amber-700 italic">Awaiting Admin Review</span>
                        )}
                      </td>
                      <td className="py-3 px-4 text-right text-slate-400 font-tabular whitespace-nowrap">
                        {formatDateTime(dep.createdAt)}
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
