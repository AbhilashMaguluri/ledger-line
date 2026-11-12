import { useState } from 'react';
import type { TransactionHistoryResponse, TransactionType } from '../../types/financial';
import { StatusBadge } from '../common/StatusBadge';
import { MoneyDisplay } from '../common/MoneyDisplay';
import { Button } from '../common/Button';
import { EmptyState } from '../common/EmptyState';
import { Modal } from '../common/Modal';
import { formatDateTime, formatAccountNumber } from '../../utils/formatters';
import {
  ArrowDownLeft,
  ArrowUpRight,
  ArrowDownCircle,
  ArrowUpCircle,
  ArrowLeftRight,
  Copy,
  Check,
  Receipt,
  Info,
  ChevronLeft,
  ChevronRight,
  AlertCircle,
  RefreshCw,
} from 'lucide-react';

export interface TransactionHistoryTableProps {
  transactions: TransactionHistoryResponse[];
  isLoading?: boolean;
  error?: string | null;
  onRetry?: () => void;
  activeFilter?: TransactionType | 'ALL';
  onFilterChange?: (filter: TransactionType | 'ALL') => void;
  page?: number;
  pageSize?: number;
  onNextPage?: () => void;
  onPrevPage?: () => void;
  hasMore?: boolean;
  compact?: boolean;
  title?: string;
  onRefresh?: () => void;
}

export function TransactionHistoryTable({
  transactions,
  isLoading = false,
  error = null,
  onRetry,
  activeFilter = 'ALL',
  onFilterChange,
  page = 0,
  pageSize = 20,
  onNextPage,
  onPrevPage,
  hasMore = false,
  compact = false,
  title,
  onRefresh,
}: TransactionHistoryTableProps) {
  const [selectedTx, setSelectedTx] = useState<TransactionHistoryResponse | null>(null);
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const handleCopy = (text: string, id: string) => {
    navigator.clipboard.writeText(text);
    setCopiedId(id);
    setTimeout(() => setCopiedId(null), 2000);
  };

  const filterTabs: Array<{ id: TransactionType | 'ALL'; label: string }> = [
    { id: 'ALL', label: 'All Transactions' },
    { id: 'TRANSFER', label: 'Transfers' },
    { id: 'DEPOSIT', label: 'Deposits' },
    { id: 'WITHDRAWAL', label: 'Withdrawals' },
  ];

  return (
    <div className="space-y-3">
      {/* Table Controls Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2.5 pb-1">
        {title && (
          <h2 className="text-sm font-semibold text-slate-800 tracking-tight">
            {title}
          </h2>
        )}

        {/* Filter Pills */}
        {onFilterChange && (
          <div className="flex flex-wrap items-center gap-1.5 p-1 bg-slate-100 rounded-lg text-xs self-start sm:self-auto">
            {filterTabs.map((tab) => (
              <button
                key={tab.id}
                type="button"
                onClick={() => onFilterChange(tab.id)}
                className={`px-2.5 py-1 rounded-md font-medium transition-colors cursor-pointer ${
                  activeFilter === tab.id
                    ? 'bg-white text-slate-900 shadow-xs'
                    : 'text-slate-600 hover:text-slate-900 hover:bg-slate-200/60'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>
        )}

        {onRefresh && (
          <Button
            size="sm"
            variant="ghost"
            onClick={onRefresh}
            isLoading={isLoading}
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
            className="text-xs text-slate-600 hover:text-slate-900 self-end sm:self-auto"
          >
            Refresh Feed
          </Button>
        )}
      </div>

      {/* Error Banner */}
      {error && (
        <div className="p-3.5 rounded-md bg-rose-50 border border-rose-200 text-xs text-rose-800 flex items-start justify-between gap-3">
          <div className="flex items-start gap-2">
            <AlertCircle className="w-4 h-4 text-rose-600 shrink-0 mt-0.5" />
            <span>{error}</span>
          </div>
          {onRetry && (
            <Button size="sm" variant="outline" onClick={onRetry} className="h-7 text-xs border-rose-300">
              Retry
            </Button>
          )}
        </div>
      )}

      {/* Loading Skeletons */}
      {isLoading && (
        <div className="p-4 space-y-3 bg-white rounded-lg border border-slate-200">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="flex items-center justify-between py-2 border-b border-slate-100 last:border-0 animate-pulse">
              <div className="space-y-1.5">
                <div className="w-24 h-4 bg-slate-200 rounded" />
                <div className="w-36 h-3 bg-slate-100 rounded" />
              </div>
              <div className="w-20 h-4 bg-slate-200 rounded" />
            </div>
          ))}
        </div>
      )}

      {/* Empty State */}
      {!isLoading && !error && transactions.length === 0 && (
        <div className="bg-white rounded-lg border border-slate-200 p-8">
          <EmptyState
            icon={<Receipt className="w-6 h-6 text-slate-400" />}
            title="No Transactions Found"
            description={
              activeFilter === 'ALL'
                ? 'No money movement has been recorded for this account yet. Approved deposits, withdrawals, and transfers will appear here.'
                : `No ${activeFilter.toLowerCase()} transactions match the selected filter.`
            }
          />
        </div>
      )}

      {/* Transactions Table */}
      {!isLoading && !error && transactions.length > 0 && (
        <div className="overflow-x-auto rounded-lg border border-slate-200 bg-white">
          <table className="w-full text-left text-xs divide-y divide-slate-200">
            <thead className="bg-slate-50 text-slate-500 font-semibold tracking-wider uppercase text-[11px]">
              <tr>
                <th className="py-2.5 px-3.5">Type & Direction</th>
                <th className="py-2.5 px-3.5">Amount</th>
                <th className="py-2.5 px-3.5">Counterparty</th>
                <th className="py-2.5 px-3.5">Reference</th>
                <th className="py-2.5 px-3.5">Date & Time</th>
                <th className="py-2.5 px-3.5 text-right">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {transactions.map((tx) => {
                const isCredit = tx.direction === 'CREDIT';
                return (
                  <tr
                    key={tx.id}
                    onClick={() => setSelectedTx(tx)}
                    className="hover:bg-slate-50/80 transition-colors cursor-pointer group"
                  >
                    {/* Type & Direction */}
                    <td className="py-3 px-3.5 whitespace-nowrap">
                      <div className="flex items-center gap-2">
                        {tx.transactionType === 'DEPOSIT' && (
                          <div className="w-7 h-7 rounded-full bg-emerald-50 border border-emerald-200 flex items-center justify-center text-emerald-700">
                            <ArrowDownCircle className="w-3.5 h-3.5" />
                          </div>
                        )}
                        {tx.transactionType === 'WITHDRAWAL' && (
                          <div className="w-7 h-7 rounded-full bg-amber-50 border border-amber-200 flex items-center justify-center text-amber-700">
                            <ArrowUpCircle className="w-3.5 h-3.5" />
                          </div>
                        )}
                        {(tx.transactionType === 'TRANSFER' || tx.transactionType === 'INTERNAL_TRANSFER') && (
                          <div className="w-7 h-7 rounded-full bg-blue-50 border border-blue-200 flex items-center justify-center text-blue-700">
                            <ArrowLeftRight className="w-3.5 h-3.5" />
                          </div>
                        )}

                        <div>
                          <div className="flex items-center gap-1.5">
                            <span className="font-semibold text-slate-900">
                              {tx.transactionType === 'TRANSFER' || tx.transactionType === 'INTERNAL_TRANSFER'
                                ? 'Transfer'
                                : tx.transactionType === 'DEPOSIT'
                                ? 'Deposit'
                                : 'Withdrawal'}
                            </span>
                            <span
                              className={`inline-flex items-center gap-0.5 text-[10px] font-bold px-1.5 py-0.2 rounded border ${
                                isCredit
                                  ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                                  : 'bg-rose-50 text-rose-700 border-rose-200'
                              }`}
                            >
                              {isCredit ? (
                                <ArrowDownLeft className="w-2.5 h-2.5" />
                              ) : (
                                <ArrowUpRight className="w-2.5 h-2.5" />
                              )}
                              {tx.direction}
                            </span>
                          </div>
                          {tx.description && (
                            <span className="text-[11px] text-slate-500 block truncate max-w-xs">
                              {tx.description}
                            </span>
                          )}
                        </div>
                      </div>
                    </td>

                    {/* Amount */}
                    <td className="py-3 px-3.5 whitespace-nowrap font-medium">
                      <div className="flex items-baseline gap-1">
                        <span
                          className={`font-semibold ${
                            isCredit ? 'text-emerald-700' : 'text-rose-700'
                          }`}
                        >
                          {isCredit ? '+' : '−'}
                        </span>
                        <MoneyDisplay
                          amount={tx.amount}
                          size="sm"
                          className={isCredit ? 'text-emerald-700' : 'text-rose-700 font-semibold'}
                        />
                      </div>
                    </td>

                    {/* Counterparty */}
                    <td className="py-3 px-3.5 whitespace-nowrap text-slate-700 font-tabular">
                      {tx.counterparty === 'SYSTEM_SETTLEMENT' ? (
                        <span className="inline-flex items-center gap-1 text-[11px] text-slate-500 bg-slate-100 px-2 py-0.5 rounded border border-slate-200">
                          System Settlement Clearing
                        </span>
                      ) : tx.counterparty ? (
                        <span className="font-medium text-slate-800">
                          {formatAccountNumber(tx.counterparty)}
                        </span>
                      ) : (
                        <span className="text-slate-400">—</span>
                      )}
                    </td>

                    {/* Reference */}
                    <td className="py-3 px-3.5 whitespace-nowrap">
                      <div className="flex items-center gap-1.5 font-mono text-[11px] text-slate-700">
                        <span>{tx.referenceNumber}</span>
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            handleCopy(tx.referenceNumber, tx.id);
                          }}
                          className="p-1 rounded text-slate-400 hover:text-slate-700 transition-colors cursor-pointer"
                          title="Copy reference number"
                        >
                          {copiedId === tx.id ? (
                            <Check className="w-3 h-3 text-emerald-600" />
                          ) : (
                            <Copy className="w-3 h-3" />
                          )}
                        </button>
                      </div>
                    </td>

                    {/* Date */}
                    <td className="py-3 px-3.5 whitespace-nowrap text-slate-500 text-[11px]">
                      {formatDateTime(tx.createdAt)}
                    </td>

                    {/* Status */}
                    <td className="py-3 px-3.5 whitespace-nowrap text-right">
                      <StatusBadge status={tx.status} size="sm" />
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* Pagination Controls */}
      {!compact && (onNextPage || onPrevPage) && (
        <div className="flex items-center justify-between pt-2 px-1 text-xs text-slate-600">
          <span>Page {page + 1}</span>
          <div className="flex items-center gap-2">
            <Button
              size="sm"
              variant="outline"
              onClick={onPrevPage}
              disabled={page === 0 || isLoading}
              leftIcon={<ChevronLeft className="w-3.5 h-3.5" />}
              className="h-7 text-xs px-2.5"
            >
              Previous
            </Button>
            <Button
              size="sm"
              variant="outline"
              onClick={onNextPage}
              disabled={!hasMore || transactions.length < pageSize || isLoading}
              rightIcon={<ChevronRight className="w-3.5 h-3.5" />}
              className="h-7 text-xs px-2.5"
            >
              Next
            </Button>
          </div>
        </div>
      )}

      {/* Transaction Details Modal */}
      {selectedTx && (
        <Modal
          isOpen={Boolean(selectedTx)}
          onClose={() => setSelectedTx(null)}
          title="Transaction Audit Record"
          description={`Reference: ${selectedTx.referenceNumber}`}
        >
          <div className="space-y-4 text-xs">
            <div className="p-3 bg-slate-50 rounded-lg border border-slate-200/80 space-y-2">
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Operation</span>
                <span className="font-semibold text-slate-900">{selectedTx.transactionType}</span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Direction</span>
                <span className={`font-bold ${selectedTx.direction === 'CREDIT' ? 'text-emerald-700' : 'text-rose-700'}`}>
                  {selectedTx.direction}
                </span>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Amount</span>
                <div className="font-tabular font-bold text-sm">
                  <MoneyDisplay amount={selectedTx.amount} size="md" />
                </div>
              </div>
              <div className="flex items-center justify-between">
                <span className="text-slate-500">Status</span>
                <StatusBadge status={selectedTx.status} size="sm" />
              </div>
            </div>

            <div className="divide-y divide-slate-100 border border-slate-200 rounded-md">
              <div className="py-2 px-3 flex justify-between">
                <span className="text-slate-500">Transaction ID</span>
                <span className="font-mono text-slate-800 text-[11px] select-all">{selectedTx.id}</span>
              </div>
              {selectedTx.sourceAccountNumber && (
                <div className="py-2 px-3 flex justify-between">
                  <span className="text-slate-500">Source Account</span>
                  <span className="font-mono text-slate-800">{selectedTx.sourceAccountNumber}</span>
                </div>
              )}
              {selectedTx.destinationAccountNumber && (
                <div className="py-2 px-3 flex justify-between">
                  <span className="text-slate-500">Destination Account</span>
                  <span className="font-mono text-slate-800">{selectedTx.destinationAccountNumber}</span>
                </div>
              )}
              {selectedTx.counterparty && (
                <div className="py-2 px-3 flex justify-between">
                  <span className="text-slate-500">Counterparty</span>
                  <span className="font-mono text-slate-800">{selectedTx.counterparty}</span>
                </div>
              )}
              {selectedTx.description && (
                <div className="py-2 px-3 flex justify-between">
                  <span className="text-slate-500">Narration</span>
                  <span className="text-slate-800 font-medium">{selectedTx.description}</span>
                </div>
              )}
              <div className="py-2 px-3 flex justify-between">
                <span className="text-slate-500">Initiated At</span>
                <span className="text-slate-800">{formatDateTime(selectedTx.createdAt)}</span>
              </div>
              {selectedTx.completedAt && (
                <div className="py-2 px-3 flex justify-between">
                  <span className="text-slate-500">Completed At</span>
                  <span className="text-slate-800">{formatDateTime(selectedTx.completedAt)}</span>
                </div>
              )}
            </div>

            <div className="p-3 bg-slate-50 rounded-md border border-slate-200 text-slate-600 text-[11px] flex items-start gap-2">
              <Info className="w-4 h-4 text-slate-500 shrink-0 mt-0.5" />
              <span>
                This transaction was committed through an ACID database transaction with double-entry journal balance verification.
              </span>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
}
