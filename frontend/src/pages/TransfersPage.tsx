import React, { useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { Card, CardHeader, CardTitle, CardContent } from '../components/common/Card';
import { InputField } from '../components/common/InputField';
import { Button } from '../components/common/Button';
import { MoneyDisplay } from '../components/common/MoneyDisplay';
import { AlertBanner } from '../components/common/AlertBanner';
import { financialApi } from '../api/financialApi';
import type { TransferResponse } from '../types/financial';
import { formatAccountNumber, generateIdempotencyKey, formatINR } from '../utils/formatters';
import {
  ArrowLeftRight,
  RefreshCw,
  Key,
  ShieldCheck,
  CheckCircle2,
  Copy,
  Check,
} from 'lucide-react';

export function TransfersPage() {
  const { account, refreshAccount } = useAuth();

  const [destinationAcc, setDestinationAcc] = useState('');
  const [amount, setAmount] = useState('');
  const [description, setDescription] = useState('');
  const [idempotencyKey, setIdempotencyKey] = useState<string>(() => generateIdempotencyKey());

  const [isLoading, setIsLoading] = useState(false);
  const [successResponse, setSuccessResponse] = useState<TransferResponse | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [copiedRef, setCopiedRef] = useState(false);

  const currentBalance = account?.balance ?? 0;
  const numericAmount = parseFloat(amount);

  // Validations
  const isPositiveAmount = !isNaN(numericAmount) && numericAmount > 0;
  const isOverdraft = !isNaN(numericAmount) && numericAmount > currentBalance;
  const isSelfTransfer =
    destinationAcc.trim().length > 0 &&
    (destinationAcc.trim() === account?.accountNumber ||
      destinationAcc.trim().toLowerCase() === account?.id?.toLowerCase());

  const isFormValid =
    Boolean(account?.id) &&
    destinationAcc.trim().length > 0 &&
    !isSelfTransfer &&
    isPositiveAmount &&
    !isOverdraft;

  const handleRegenerateKey = () => {
    setIdempotencyKey(generateIdempotencyKey());
  };

  const handleCopyRef = (ref: string) => {
    navigator.clipboard.writeText(ref);
    setCopiedRef(true);
    setTimeout(() => setCopiedRef(false), 2000);
  };

  const handleResetForNewTransfer = () => {
    setDestinationAcc('');
    setAmount('');
    setDescription('');
    setSuccessResponse(null);
    setErrorMessage(null);
    setIdempotencyKey(generateIdempotencyKey());
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!account?.id) {
      setErrorMessage('No active source account found.');
      return;
    }

    if (isSelfTransfer) {
      setErrorMessage('Cannot transfer funds to your own account. Self-transfers are rejected.');
      return;
    }

    if (!isPositiveAmount) {
      setErrorMessage('Transfer amount must be greater than zero.');
      return;
    }

    if (isOverdraft) {
      setErrorMessage(`Transfer amount exceeds available balance (${formatINR(currentBalance)}).`);
      return;
    }

    setIsLoading(true);
    setErrorMessage(null);

    // Resolve whether destination looks like a UUID or account number
    const trimmedDest = destinationAcc.trim();
    const isUuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(trimmedDest);

    try {
      const response = await financialApi.submitTransfer(
        {
          sourceAccountId: account.id,
          destinationAccountId: isUuid ? trimmedDest : null,
          destinationAccountNumber: isUuid ? null : trimmedDest,
          amount: numericAmount,
          currency: 'INR',
          description: description.trim() || undefined,
        },
        idempotencyKey
      );

      setSuccessResponse(response);
      setErrorMessage(null);

      // Immediately refresh live account balance
      await refreshAccount();
    } catch (err: unknown) {
      // NOTE: We deliberately preserve the SAME idempotencyKey on error so the user can retry safely
      const msg = err instanceof Error ? err.message : 'Transfer execution failed.';
      setErrorMessage(msg);
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="space-y-6 max-w-4xl">
      <div>
        <h1 className="text-xl font-bold text-slate-900 tracking-tight">
          Internal Account Transfer
        </h1>
        <p className="text-xs text-slate-500 mt-0.5">
          Atomic double-entry money movement between LedgerLine customer accounts with pessimistic row locking and idempotency protection.
        </p>
      </div>

      {/* Success Confirmation Card */}
      {successResponse && (
        <div className="p-5 rounded-lg bg-emerald-50 border border-emerald-200 text-emerald-950 space-y-4">
          <div className="flex items-start gap-3">
            <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
            <div className="flex-1">
              <h3 className="font-semibold text-sm text-emerald-950">
                Transfer Successfully Executed & Settled
              </h3>
              <p className="text-xs text-emerald-800 mt-0.5">
                Funds have been atomically debited from your account and credited to beneficiary{' '}
                <strong className="font-mono">{successResponse.destinationAccountNumber}</strong>.
              </p>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-4 gap-3 p-3 bg-white/80 rounded-md border border-emerald-200/60 text-xs">
            <div>
              <span className="text-slate-500 block text-[11px]">Transaction Reference</span>
              <div className="flex items-center gap-1 font-mono font-semibold text-slate-900">
                <span>{successResponse.referenceNumber}</span>
                <button
                  type="button"
                  onClick={() => handleCopyRef(successResponse.referenceNumber)}
                  className="p-0.5 text-slate-400 hover:text-slate-700 cursor-pointer"
                  title="Copy reference"
                >
                  {copiedRef ? <Check className="w-3 h-3 text-emerald-600" /> : <Copy className="w-3 h-3" />}
                </button>
              </div>
            </div>

            <div>
              <span className="text-slate-500 block text-[11px]">Amount Debited</span>
              <span className="font-semibold text-rose-700">
                − {formatINR(successResponse.amount)}
              </span>
            </div>

            <div>
              <span className="text-slate-500 block text-[11px]">Recipient Account</span>
              <span className="font-mono font-medium text-slate-800">
                {successResponse.destinationAccountNumber}
              </span>
            </div>

            <div>
              <span className="text-slate-500 block text-[11px]">Ledger Status</span>
              <span className="font-semibold text-emerald-700">
                {successResponse.status}
              </span>
            </div>
          </div>

          <div className="flex items-center justify-between pt-1">
            <span className="text-[11px] text-emerald-800">
              Balanced journal entry posted to the double-entry ledger.
            </span>
            <Button size="sm" variant="outline" onClick={handleResetForNewTransfer} className="bg-white">
              Make Another Transfer
            </Button>
          </div>
        </div>
      )}

      {/* Error Alert */}
      {errorMessage && (
        <AlertBanner
          type="error"
          title="Transfer Not Processed"
          message={
            <div>
              <p>{errorMessage}</p>
              <p className="mt-1 text-[11px] text-rose-700">
                Your Idempotency Key has been preserved. If this was a network interruption, you can safely click "Retry Transfer" without risk of duplicate money movement.
              </p>
            </div>
          }
        />
      )}

      {/* Main Transfer Card */}
      <Card>
        <CardHeader>
          <div className="flex items-center gap-2">
            <ArrowLeftRight className="w-4 h-4 text-slate-700" />
            <CardTitle>Transfer Initiation</CardTitle>
          </div>
          <div className="flex items-center gap-2 text-xs">
            <span className="text-slate-500">Available Balance:</span>
            <MoneyDisplay amount={currentBalance} size="sm" className="font-semibold text-slate-900" />
          </div>
        </CardHeader>
        <CardContent className="p-5">
          <form onSubmit={handleSubmit} className="space-y-4 max-w-xl">
            {/* Source Account (Fixed to caller's account) */}
            <InputField
              label="Source Account"
              type="text"
              value={`${formatAccountNumber(account?.accountNumber)} (Your Primary Operational Account)`}
              disabled
              helperText="Enforced by account ownership invariant"
            />

            {/* Destination Account */}
            <InputField
              label="Destination Account Number or UUID"
              type="text"
              placeholder="e.g. LL-1000000002"
              value={destinationAcc}
              onChange={(e) => {
                setDestinationAcc(e.target.value);
                setErrorMessage(null);
              }}
              error={
                isSelfTransfer
                  ? 'Cannot transfer funds to your own account. Self-transfers are not permitted.'
                  : undefined
              }
              helperText="Enter the beneficiary's active LedgerLine account number (or account UUID)"
              required
            />

            {/* Amount */}
            <InputField
              label="Transfer Amount (INR ₹)"
              type="number"
              step="0.01"
              min="0.01"
              placeholder="e.g. 2000.00"
              value={amount}
              onChange={(e) => {
                setAmount(e.target.value);
                setErrorMessage(null);
              }}
              error={
                isOverdraft
                  ? `Amount exceeds available balance (${formatINR(currentBalance)})`
                  : undefined
              }
              required
            />

            {/* Reference Note / Narration */}
            <InputField
              label="Reference Note / Narration (Optional)"
              type="text"
              placeholder="e.g. Split dinner bill, reimbursement"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              helperText="Recorded on the transaction audit ledger"
            />

            {/* Transfer Calculation Breakdown */}
            {isPositiveAmount && !isOverdraft && !isSelfTransfer && (
              <div className="p-3 bg-slate-50 border border-slate-200 rounded-md text-xs space-y-1.5 font-tabular">
                <div className="flex justify-between text-slate-600">
                  <span>Current Balance:</span>
                  <span>{formatINR(currentBalance)}</span>
                </div>
                <div className="flex justify-between text-rose-700 font-medium">
                  <span>Transfer Deduction:</span>
                  <span>− {formatINR(numericAmount)}</span>
                </div>
                <div className="flex justify-between text-slate-900 font-semibold border-t border-slate-200 pt-1">
                  <span>Balance After Transfer:</span>
                  <span>{formatINR(currentBalance - numericAmount)}</span>
                </div>
              </div>
            )}

            {/* Idempotency Key Specification */}
            <div className="p-3 rounded-md bg-slate-50 border border-slate-200 text-xs space-y-2">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-1.5 font-semibold text-slate-800">
                  <Key className="w-3.5 h-3.5 text-slate-600" />
                  <span>Idempotency Key (RFC4122 v4):</span>
                </div>
                <button
                  type="button"
                  onClick={handleRegenerateKey}
                  className="inline-flex items-center gap-1 text-[11px] text-slate-500 hover:text-slate-800 cursor-pointer"
                  title="Generate a new key for a new transfer"
                >
                  <RefreshCw className="w-3 h-3" />
                  <span>New Key</span>
                </button>
              </div>
              <div className="font-mono text-[11px] text-slate-700 bg-white p-2 rounded border border-slate-200 break-all select-all">
                {idempotencyKey}
              </div>
              <p className="text-[11px] text-slate-500 leading-relaxed">
                Prevents duplicate money movement upon retries. If a transfer fails, the same key is preserved for your safe retry.
              </p>
            </div>

            <div className="pt-2">
              <Button
                type="submit"
                disabled={!isFormValid || isLoading}
                isLoading={isLoading}
                leftIcon={<ArrowLeftRight className="w-4 h-4" />}
                className="w-full sm:w-auto"
              >
                {isLoading ? 'Processing Transfer...' : 'Confirm & Execute Transfer'}
              </Button>
            </div>
          </form>
        </CardContent>
      </Card>

      {/* Financial Guarantee Card */}
      <div className="p-4 rounded-lg bg-slate-50 border border-slate-200 flex items-start gap-3 text-xs text-slate-600">
        <ShieldCheck className="w-5 h-5 text-emerald-600 shrink-0 mt-0.5" />
        <div className="leading-relaxed">
          <span className="font-semibold text-slate-800 block text-xs">
            Transactional Atomicity & Deadlock Protection
          </span>
          <p className="mt-0.5">
            Internal transfers acquire pessimistic database row locks on both sender and recipient accounts in deterministic order (smaller UUID first).
            Both accounts and balanced double-entry ledger entries are committed or rolled back together in a single ACID transaction.
          </p>
        </div>
      </div>
    </div>
  );
}
