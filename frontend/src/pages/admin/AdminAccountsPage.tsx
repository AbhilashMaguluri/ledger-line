import { useState, useEffect, useCallback, useMemo } from 'react';
import { adminApi } from '../../api/adminApi';
import type { AccountSummary } from '../../types/auth';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/common/Card';
import { InputField } from '../../components/common/InputField';
import { Button } from '../../components/common/Button';
import { StatusBadge } from '../../components/common/StatusBadge';
import { MoneyDisplay } from '../../components/common/MoneyDisplay';
import { LoadingSpinner } from '../../components/common/LoadingSpinner';
import { EmptyState } from '../../components/common/EmptyState';
import { Building2, Search, RefreshCw, Database } from 'lucide-react';

export function AdminAccountsPage() {
  const [accounts, setAccounts] = useState<AccountSummary[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const [currentPage, setCurrentPage] = useState(1);
  const pageSize = 25;

  const loadAccounts = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await adminApi.getAllAccounts();
      setAccounts(data);
    } catch (err) {
      console.warn('Failed to load accounts:', err);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadAccounts();
  }, [loadAccounts]);

  useEffect(() => {
    setCurrentPage(1);
  }, [searchTerm]);

  const handleRefresh = async () => {
    setIsRefreshing(true);
    await loadAccounts();
    setIsRefreshing(false);
  };

  const filteredAccounts = useMemo(() => {
    return accounts.filter((a) => {
      return (
        a.accountNumber.toLowerCase().includes(searchTerm.toLowerCase()) ||
        a.id.toLowerCase().includes(searchTerm.toLowerCase()) ||
        a.status.toLowerCase().includes(searchTerm.toLowerCase())
      );
    });
  }, [accounts, searchTerm]);

  const totalPages = Math.max(1, Math.ceil(filteredAccounts.length / pageSize));
  const paginatedAccounts = useMemo(() => {
    const start = (currentPage - 1) * pageSize;
    return filteredAccounts.slice(start, start + pageSize);
  }, [filteredAccounts, currentPage, pageSize]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Account Directory
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Complete inventory of customer ledger containers and the core system settlement account.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          onClick={handleRefresh}
          isLoading={isRefreshing}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Refresh Accounts
        </Button>
      </div>

      <Card>
        <CardHeader className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4">
          <div className="flex items-center gap-2">
            <Building2 className="w-4 h-4 text-slate-500" />
            <CardTitle>All System Accounts ({filteredAccounts.length} of {accounts.length})</CardTitle>
          </div>

          <div className="w-64">
            <InputField
              placeholder="Search account no, UUID..."
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              leftElement={<Search className="w-3.5 h-3.5" />}
            />
          </div>
        </CardHeader>

        <CardContent className="p-0">
          {isLoading ? (
            <div className="p-12 text-center">
              <LoadingSpinner size="md" message="Loading accounts from backend..." />
            </div>
          ) : filteredAccounts.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<Building2 className="w-6 h-6 text-slate-400" />}
                title="No Accounts Match Filter"
                description="Try clearing search parameters to view all accounts."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 border-b border-slate-100 text-slate-500 uppercase tracking-wider font-semibold">
                  <tr>
                    <th className="py-2.5 px-4">Account Number</th>
                    <th className="py-2.5 px-4">Account Type</th>
                    <th className="py-2.5 px-4">Status</th>
                    <th className="py-2.5 px-4 text-right">Settled Balance</th>
                    <th className="py-2.5 px-4">Currency</th>
                    <th className="py-2.5 px-4">Account UUID</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {paginatedAccounts.map((acc) => {
                    const isSettlement = acc.accountNumber === 'SYSTEM_SETTLEMENT';

                    return (
                      <tr
                        key={acc.id}
                        className={
                          isSettlement
                            ? 'bg-amber-50/40 hover:bg-amber-50/70 transition-colors font-medium'
                            : 'hover:bg-slate-50/50 transition-colors'
                        }
                      >
                        <td className="py-3 px-4 font-mono font-semibold text-slate-900">
                          <div className="flex items-center gap-2">
                            {isSettlement && <Database className="w-3.5 h-3.5 text-amber-600" />}
                            <span>{acc.accountNumber}</span>
                          </div>
                        </td>
                        <td className="py-3 px-4">
                          {isSettlement ? (
                            <span className="text-[10px] font-semibold tracking-wider uppercase px-2 py-0.5 rounded bg-amber-100 text-amber-800 border border-amber-200">
                              Clearing Offset
                            </span>
                          ) : (
                            <span className="text-[10px] uppercase font-medium text-slate-600">
                              Customer Operational
                            </span>
                          )}
                        </td>
                        <td className="py-3 px-4">
                          <StatusBadge status={acc.status} size="sm" />
                        </td>
                        <td className="py-3 px-4 text-right">
                          <MoneyDisplay
                            amount={acc.balance}
                            size="md"
                            className={isSettlement ? 'font-bold text-amber-950' : 'font-semibold text-slate-900'}
                          />
                        </td>
                        <td className="py-3 px-4 font-mono text-slate-600">
                          {acc.currency}
                        </td>
                        <td className="py-3 px-4 font-mono text-[11px] text-slate-400">
                          {acc.id}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>

              {filteredAccounts.length > pageSize && (
                <div className="flex items-center justify-between px-4 py-3 border-t border-slate-100 text-xs text-slate-500">
                  <span>
                    Showing {(currentPage - 1) * pageSize + 1} to{' '}
                    {Math.min(currentPage * pageSize, filteredAccounts.length)} of {filteredAccounts.length} accounts
                  </span>
                  <div className="flex items-center gap-2">
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={currentPage <= 1}
                      onClick={() => setCurrentPage((p) => Math.max(1, p - 1))}
                    >
                      Previous
                    </Button>
                    <span className="font-medium text-slate-700">
                      Page {currentPage} of {totalPages}
                    </span>
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={currentPage >= totalPages}
                      onClick={() => setCurrentPage((p) => Math.min(totalPages, p + 1))}
                    >
                      Next
                    </Button>
                  </div>
                </div>
              )}
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
