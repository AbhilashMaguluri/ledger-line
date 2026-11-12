import { useEffect, useState, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { adminApi } from '../../api/adminApi';
import { financialApi } from '../../api/financialApi';
import type { UserSummary, AccountSummary } from '../../types/auth';
import type { DepositResponse } from '../../types/financial';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/common/Card';
import { Button } from '../../components/common/Button';
import { MoneyDisplay } from '../../components/common/MoneyDisplay';
import { LoadingSpinner } from '../../components/common/LoadingSpinner';
import {
  Users,
  Building2,
  ClipboardCheck,
  Database,
  ArrowRight,
  RefreshCw,
  Scale,
} from 'lucide-react';

export function AdminDashboardPage() {
  const [users, setUsers] = useState<UserSummary[]>([]);
  const [accounts, setAccounts] = useState<AccountSummary[]>([]);
  const [deposits, setDeposits] = useState<DepositResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isRefreshing, setIsRefreshing] = useState(false);

  const loadAdminData = useCallback(async () => {
    try {
      const [userList, accountList, depositList] = await Promise.all([
        adminApi.getAllUsers(),
        adminApi.getAllAccounts(),
        financialApi.getAllDepositsForAdmin(),
      ]);
      setUsers(userList);
      setAccounts(accountList);
      setDeposits(depositList);
    } catch (err) {
      console.warn('Failed to load administrative data:', err);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadAdminData();
  }, [loadAdminData]);

  const handleRefresh = async () => {
    setIsRefreshing(true);
    await loadAdminData();
    setIsRefreshing(false);
  };

  const pendingDeposits = deposits.filter((d) => d.status === 'PENDING');
  const settlementAccount = accounts.find((a) => a.accountNumber === 'SYSTEM_SETTLEMENT');
  const customerAccounts = accounts.filter((a) => a.accountNumber !== 'SYSTEM_SETTLEMENT');
  const totalCustomerLiquidity = customerAccounts.reduce(
    (sum, a) => sum + (typeof a.balance === 'number' ? a.balance : parseFloat(String(a.balance) || '0')),
    0
  );

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900 tracking-tight">
            Platform Operations & Compliance
          </h1>
          <p className="text-xs text-slate-500 mt-0.5">
            Real-time oversight of all LedgerLine users, accounts, and double-entry settlements.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          onClick={handleRefresh}
          isLoading={isRefreshing}
          leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
        >
          Refresh Metrics
        </Button>
      </div>

      {isLoading ? (
        <div className="p-12 text-center">
          <LoadingSpinner size="lg" message="Loading administrative metrics..." />
        </div>
      ) : (
        <>
          {/* Top Metrics Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <Card className="border-slate-200">
              <CardContent className="p-5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                    Total Registered Users
                  </span>
                  <div className="w-8 h-8 rounded bg-slate-100 flex items-center justify-center text-slate-600">
                    <Users className="w-4 h-4" />
                  </div>
                </div>
                <div className="text-2xl font-bold text-slate-900 font-tabular mt-2">
                  {users.length}
                </div>
                <Link
                  to="/admin/users"
                  className="mt-3 inline-flex items-center gap-1 text-xs text-slate-600 hover:text-slate-900 font-medium"
                >
                  <span>Inspect user directory</span>
                  <ArrowRight className="w-3 h-3" />
                </Link>
              </CardContent>
            </Card>

            <Card className="border-slate-200">
              <CardContent className="p-5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                    Active Accounts
                  </span>
                  <div className="w-8 h-8 rounded bg-slate-100 flex items-center justify-center text-slate-600">
                    <Building2 className="w-4 h-4" />
                  </div>
                </div>
                <div className="text-2xl font-bold text-slate-900 font-tabular mt-2">
                  {accounts.length}
                </div>
                <Link
                  to="/admin/accounts"
                  className="mt-3 inline-flex items-center gap-1 text-xs text-slate-600 hover:text-slate-900 font-medium"
                >
                  <span>Inspect all accounts</span>
                  <ArrowRight className="w-3 h-3" />
                </Link>
              </CardContent>
            </Card>

            <Card className="border-slate-200">
              <CardContent className="p-5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                    Pending Reviews
                  </span>
                  <div className="w-8 h-8 rounded bg-amber-50 flex items-center justify-center text-amber-600">
                    <ClipboardCheck className="w-4 h-4" />
                  </div>
                </div>
                <div className="text-2xl font-bold text-slate-900 font-tabular mt-2">
                  {pendingDeposits.length}
                </div>
                <Link
                  to="/admin/deposits"
                  className="mt-3 inline-flex items-center gap-1 text-xs text-amber-700 hover:text-amber-800 font-medium"
                >
                  <span>Review deposit desk</span>
                  <ArrowRight className="w-3 h-3" />
                </Link>
              </CardContent>
            </Card>

            <Card className="border-slate-200">
              <CardContent className="p-5">
                <div className="flex items-center justify-between">
                  <span className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                    Customer Liquidity
                  </span>
                  <div className="w-8 h-8 rounded bg-emerald-50 flex items-center justify-center text-emerald-600">
                    <Scale className="w-4 h-4" />
                  </div>
                </div>
                <div className="mt-2">
                  <MoneyDisplay
                    amount={totalCustomerLiquidity}
                    size="xl"
                    className="text-slate-900"
                  />
                </div>
                <div className="text-[11px] text-slate-400 mt-2">
                  Across {customerAccounts.length} customer ledgers
                </div>
              </CardContent>
            </Card>
          </div>

          {/* Clearing Settlement Account Card */}
          <Card className="border-slate-200">
            <CardHeader className="bg-slate-50/60">
              <div className="flex items-center gap-2">
                <Database className="w-4 h-4 text-emerald-600" />
                <CardTitle>System Clearing & Double-Entry Equilibrium</CardTitle>
              </div>
            </CardHeader>
            <CardContent className="p-5">
              <div className="flex flex-col md:flex-row md:items-center justify-between gap-6">
                <div className="space-y-1">
                  <div className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                    Clearing Account Identifier
                  </div>
                  <div className="text-base font-bold font-mono text-slate-900">
                    {settlementAccount?.accountNumber || 'SYSTEM_SETTLEMENT'}
                  </div>
                  <p className="text-xs text-slate-500 max-w-xl leading-relaxed">
                    Dedicated system-owned offset container pre-seeded during schema initialization.
                    Every simulated deposit credits the customer and debits this account to guarantee
                    total debits equal total credits across all transactions.
                  </p>
                </div>

                <div className="text-left md:text-right shrink-0">
                  <div className="text-xs font-semibold text-slate-500 uppercase tracking-wider">
                    Settlement Balance
                  </div>
                  <MoneyDisplay
                    amount={settlementAccount?.balance ?? 0}
                    size="xl"
                    className="text-slate-800 mt-0.5"
                  />
                  <div className="text-[11px] text-slate-400 mt-1 font-mono">
                    Status: {settlementAccount?.status || 'ACTIVE'}
                  </div>
                </div>
              </div>
            </CardContent>
          </Card>
        </>
      )}
    </div>
  );
}
