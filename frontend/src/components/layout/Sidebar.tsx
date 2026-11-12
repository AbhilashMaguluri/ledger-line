import { NavLink } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { cn } from '../../utils/cn';
import {
  LayoutDashboard,
  CreditCard,
  ArrowDownCircle,
  ArrowUpCircle,
  ArrowLeftRight,
  Receipt,
  Users,
  Building2,
  ClipboardCheck,
  ShieldAlert,
  X,
} from 'lucide-react';

interface SidebarProps {
  isMobileOpen?: boolean;
  onCloseMobile?: () => void;
}

export function Sidebar({ isMobileOpen = false, onCloseMobile }: SidebarProps) {
  const { isAdmin } = useAuth();

  const customerNav = [
    { name: 'Dashboard', to: '/app/dashboard', icon: LayoutDashboard },
    { name: 'Account Details', to: '/app/account', icon: CreditCard },
    { name: 'Deposit Requests', to: '/app/deposits', icon: ArrowDownCircle },
    { name: 'Instant Withdrawal', to: '/app/withdrawals', icon: ArrowUpCircle },
    { name: 'Internal Transfer', to: '/app/transfers', icon: ArrowLeftRight },
    { name: 'Transaction Ledger', to: '/app/transactions', icon: Receipt },
  ];

  const adminNav = [
    { name: 'Admin Overview', to: '/admin/dashboard', icon: LayoutDashboard },
    { name: 'User Directory', to: '/admin/users', icon: Users },
    { name: 'Account Directory', to: '/admin/accounts', icon: Building2 },
    { name: 'Deposit Approvals', to: '/admin/deposits', icon: ClipboardCheck },
  ];

  const navItems = isAdmin ? adminNav : customerNav;

  const content = (
    <div className="flex flex-col h-full bg-white border-r border-slate-200">
      {/* Mobile Header */}
      <div className="lg:hidden p-4 border-b border-slate-100 flex items-center justify-between">
        <span className="font-semibold text-sm text-slate-800">
          {isAdmin ? 'Admin Console' : 'Navigation'}
        </span>
        <button
          type="button"
          onClick={onCloseMobile}
          className="p-1 rounded text-slate-400 hover:text-slate-600 hover:bg-slate-100"
          aria-label="Close navigation"
        >
          <X className="w-5 h-5" />
        </button>
      </div>

      {/* Nav List */}
      <nav className="p-3 space-y-1 flex-1 overflow-y-auto" aria-label="Main Navigation">
        <div className="px-3 py-2 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
          {isAdmin ? 'Platform Operations' : 'Personal Banking'}
        </div>

        {navItems.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            onClick={onCloseMobile}
            className={({ isActive }) =>
              cn(
                'flex items-center gap-3 px-3 py-2.5 rounded-md text-sm font-medium transition-colors',
                isActive
                  ? 'bg-slate-900 text-white shadow-xs'
                  : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100'
              )
            }
          >
            <item.icon className="w-4 h-4 shrink-0" />
            <span>{item.name}</span>
          </NavLink>
        ))}
      </nav>

      {/* Regulatory / System Footer Note */}
      <div className="p-4 border-t border-slate-100 bg-slate-50/50">
        <div className="flex items-start gap-2.5 text-xs text-slate-500">
          <ShieldAlert className="w-4 h-4 text-slate-400 shrink-0 mt-0.5" />
          <div className="leading-tight">
            <span className="font-medium text-slate-700 block mb-0.5">
              Simulated Financial Ledger
            </span>
            <span className="text-[11px] text-slate-500">
              Double-entry balanced. All funds internal to LedgerLine.
            </span>
          </div>
        </div>
      </div>
    </div>
  );

  return (
    <>
      {/* Desktop Sidebar */}
      <aside className="hidden lg:block w-64 shrink-0 h-[calc(100vh-4rem)] sticky top-16">
        {content}
      </aside>

      {/* Mobile Drawer */}
      {isMobileOpen && (
        <aside aria-label="Mobile Navigation Drawer" className="fixed inset-0 z-50 lg:hidden flex">
          <div
            className="fixed inset-0 bg-slate-900/60 backdrop-blur-xs transition-opacity"
            onClick={onCloseMobile}
            aria-hidden="true"
          />
          <div className="relative w-72 max-w-[85vw] h-full shadow-2xl z-10 animate-in slide-in-from-left duration-200">
            {content}
          </div>
        </aside>
      )}
    </>
  );
}
