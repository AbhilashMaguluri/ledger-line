import { useState, useEffect, useCallback, useMemo } from 'react';
import { financialApi } from '../../api/financialApi';
import type { DepositResponse } from '../../types/financial';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/common/Card';
import { Button } from '../../components/common/Button';
import { StatusBadge } from '../../components/common/StatusBadge';
import { MoneyDisplay } from '../../components/common/MoneyDisplay';
import { LoadingSpinner } from '../../components/common/LoadingSpinner';
import { EmptyState } from '../../components/common/EmptyState';
import { AlertBanner } from '../../components/common/AlertBanner';
import { Modal } from '../../components/common/Modal';
import { InputField } from '../../components/common/InputField';
import { formatDateTime } from '../../utils/formatters';
import {
  ClipboardCheck,
  CheckCircle,
  XCircle,
  RefreshCw,
} from 'lucide-react';

export function AdminDepositsPage() {
  const [deposits, setDeposits] = useState<DepositResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [statusFilter, setStatusFilter] = useState<string>('PENDING');

  // Modal State
  const [activeModal, setActiveModal] = useState<{
    deposit: DepositResponse;
    action: 'approve' | 'reject';
  } | null>(null);
  const [rejectionNotes, setRejectionNotes] = useState('');
  const [isProcessing, setIsProcessing] = useState(false);
  const [alert, setAlert] = useState<{ type: 'success' | 'error'; message: string } | null>(null);

  const loadDeposits = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await financialApi.getAllDepositsForAdmin();
      setDeposits(data);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Failed to retrieve deposits from backend.';
      setAlert({ type: 'error', message: msg });
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadDeposits();
  }, [loadDeposits]);

  const handleRefresh = async () => {
    setIsRefreshing(true);
    await loadDeposits();
    setIsRefreshing(false);
  };

  const filteredDeposits = useMemo(() => {
    if (statusFilter === 'ALL') return deposits;
    return deposits.filter((d) => d.status === statusFilter);
  }, [deposits, statusFilter]);

  const handleOpenAction = (deposit: DepositResponse, action: 'approve' | 'reject') => {
    setRejectionNotes('');
    setActiveModal({ deposit, action });
  };

  const handleConfirmAction = async () => {
    if (!activeModal) return;
    setIsProcessing(true);
    setAlert(null);

    const isApprove = activeModal.action === 'approve';
    try {
      if (isApprove) {
        await financialApi.approveDeposit(activeModal.deposit.id);
        setAlert({
          type: 'success',
          message: `Deposit of ₹${activeModal.deposit.amount.toFixed(2)} for account ${activeModal.deposit.accountNumber} APPROVED. Credited atomically against SYSTEM_SETTLEMENT.`,
        });
      } else {
        await financialApi.rejectDeposit(
          activeModal.deposit.id,
          rejectionNotes.trim() || undefined
        );
        setAlert({
          type: 'success',
          message: `Deposit request of ₹${activeModal.deposit.amount.toFixed(2)} REJECTED. Rejection reason recorded in audit trail.`,
        });
      }

      setActiveModal(null);
      await loadDeposits();
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Action failed on backend.';
      setAlert({ type: 'error', message: msg });
    } finally {
      setIsProcessing(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Deposit Review Desk
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Evaluate, approve, or reject customer deposit requests with atomic double-entry posting.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          onClick={handleRefresh}
          isLoading={isRefreshing}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Refresh Queue
        </Button>
      </div>

      {alert && (
        <AlertBanner
          type={alert.type}
          message={alert.message}
          onDismiss={() => setAlert(null)}
        />
      )}

      <Card>
        <CardHeader className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4">
          <div className="flex items-center gap-2">
            <ClipboardCheck className="w-4 h-4 text-slate-500" />
            <CardTitle>Deposit Review Queue ({filteredDeposits.length})</CardTitle>
          </div>

          <div className="flex items-center gap-2">
            <span className="text-xs text-slate-500">Filter Status:</span>
            <select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="text-xs border border-slate-300 rounded-md py-1.5 px-2.5 bg-white text-slate-700 focus-visible:outline-slate-800"
            >
              <option value="PENDING">Pending Review</option>
              <option value="APPROVED">Approved</option>
              <option value="REJECTED">Rejected</option>
              <option value="ALL">All Requests</option>
            </select>
          </div>
        </CardHeader>

        <CardContent className="p-0">
          {isLoading ? (
            <div className="p-12 text-center">
              <LoadingSpinner size="md" message="Loading deposit requests from backend..." />
            </div>
          ) : filteredDeposits.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<ClipboardCheck className="w-6 h-6 text-slate-400" />}
                title={`No ${statusFilter.toLowerCase()} deposits`}
                description="The deposit review queue is currently clear for the selected filter."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 border-b border-slate-100 text-slate-500 uppercase tracking-wider font-semibold">
                  <tr>
                    <th className="py-2.5 px-4">Deposit ID</th>
                    <th className="py-2.5 px-4">Account No</th>
                    <th className="py-2.5 px-4">Amount</th>
                    <th className="py-2.5 px-4">External Reference</th>
                    <th className="py-2.5 px-4">Status</th>
                    <th className="py-2.5 px-4">Rejection Reason / Notes</th>
                    <th className="py-2.5 px-4 text-right">Submitted</th>
                    <th className="py-2.5 px-4 text-center">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {filteredDeposits.map((dep) => (
                    <tr key={dep.id} className="hover:bg-slate-50/50 transition-colors">
                      <td className="py-3 px-4 font-mono text-[11px] text-slate-700">
                        {dep.id.substring(0, 8)}...
                      </td>
                      <td className="py-3 px-4 font-mono font-medium text-slate-800">
                        {dep.accountNumber}
                      </td>
                      <td className="py-3 px-4">
                        <MoneyDisplay amount={dep.amount} size="md" type="credit" />
                      </td>
                      <td className="py-3 px-4 font-mono text-slate-700">
                        {dep.externalReference || '—'}
                      </td>
                      <td className="py-3 px-4">
                        <StatusBadge status={dep.status} size="sm" />
                      </td>
                      <td className="py-3 px-4 text-slate-600">
                        {dep.rejectionReason ? (
                          <span className="text-rose-700 italic">{dep.rejectionReason}</span>
                        ) : dep.status === 'APPROVED' ? (
                          <span className="text-emerald-700 font-medium">Credited</span>
                        ) : (
                          <span className="text-slate-400">—</span>
                        )}
                      </td>
                      <td className="py-3 px-4 text-right text-slate-400 font-tabular whitespace-nowrap">
                        {formatDateTime(dep.createdAt)}
                      </td>
                      <td className="py-3 px-4 text-center">
                        {dep.status === 'PENDING' ? (
                          <div className="inline-flex items-center gap-1.5">
                            <Button
                              size="sm"
                              variant="outline"
                              onClick={() => handleOpenAction(dep, 'approve')}
                              className="text-emerald-700 hover:bg-emerald-50 hover:border-emerald-300 h-7 px-2 text-xs"
                              leftIcon={<CheckCircle className="w-3 h-3 text-emerald-600" />}
                            >
                              Approve
                            </Button>
                            <Button
                              size="sm"
                              variant="outline"
                              onClick={() => handleOpenAction(dep, 'reject')}
                              className="text-rose-700 hover:bg-rose-50 hover:border-rose-300 h-7 px-2 text-xs"
                              leftIcon={<XCircle className="w-3 h-3 text-rose-600" />}
                            >
                              Reject
                            </Button>
                          </div>
                        ) : (
                          <span className="text-[11px] text-slate-400 italic">
                            Completed
                          </span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </CardContent>
      </Card>

      {/* Review Confirmation Modal */}
      {activeModal && (
        <Modal
          isOpen={!!activeModal}
          onClose={() => setActiveModal(null)}
          title={
            activeModal.action === 'approve'
              ? 'Approve Customer Deposit'
              : 'Reject Deposit Request'
          }
          description={`Target Account: ${activeModal.deposit.accountNumber} (ID: ${activeModal.deposit.id.substring(0, 8)}...)`}
          footer={
            <>
              <Button
                variant="outline"
                size="sm"
                onClick={() => setActiveModal(null)}
                disabled={isProcessing}
              >
                Cancel
              </Button>
              <Button
                variant={activeModal.action === 'approve' ? 'primary' : 'destructive'}
                size="sm"
                onClick={handleConfirmAction}
                isLoading={isProcessing}
              >
                {activeModal.action === 'approve'
                  ? 'Confirm Approval & Commit Funds'
                  : 'Confirm Rejection'}
              </Button>
            </>
          }
        >
          <div className="space-y-4">
            <div className="p-3 bg-slate-50 border border-slate-200 rounded-md text-xs space-y-1.5">
              <div className="flex justify-between">
                <span className="text-slate-500">Requested Amount:</span>
                <span className="font-bold text-slate-900 font-mono">
                  ₹{activeModal.deposit.amount.toFixed(2)}
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-500">External Slip / Reference:</span>
                <span className="text-slate-700 font-mono">
                  {activeModal.deposit.externalReference || 'None provided'}
                </span>
              </div>
            </div>

            {activeModal.action === 'approve' ? (
              <p className="text-xs text-slate-600 leading-relaxed">
                Approving this deposit will acquire a row lock on account{' '}
                <strong className="font-mono">{activeModal.deposit.accountNumber}</strong>,
                credit the balance, post debit ledger entries against{' '}
                <strong className="font-mono">SYSTEM_SETTLEMENT</strong>, and record an audit log event.
              </p>
            ) : (
              <InputField
                label="Rejection Reason (Recorded in audit trail)"
                placeholder="e.g. Unverified reference slip, mismatched external identifier"
                value={rejectionNotes}
                onChange={(e) => setRejectionNotes(e.target.value)}
                maxLength={500}
                required
                helperText="Will be displayed to the customer and permanently logged."
              />
            )}
          </div>
        </Modal>
      )}
    </div>
  );
}
