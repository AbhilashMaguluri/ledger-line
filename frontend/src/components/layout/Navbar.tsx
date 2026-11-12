import { useState } from 'react';
import { useAuth } from '../../context/AuthContext';
import { useHealth } from '../../context/HealthContext';
import { StatusBadge } from '../common/StatusBadge';
import { Button } from '../common/Button';
import {
  ShieldCheck,
  LogOut,
  Copy,
  Check,
  Menu,
  Activity,
  User as UserIcon,
} from 'lucide-react';

interface NavbarProps {
  onToggleMobileMenu?: () => void;
}

export function Navbar({ onToggleMobileMenu }: NavbarProps) {
  const { user, account, logout, isAdmin } = useAuth();
  const { isHealthy, statusText } = useHealth();
  const [copied, setCopied] = useState(false);

  const handleCopyAcc = () => {
    if (account?.accountNumber) {
      navigator.clipboard.writeText(account.accountNumber);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    }
  };

  return (
    <header className="sticky top-0 z-40 bg-slate-900 border-b border-slate-800 text-white">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between gap-4">
        {/* Left: Brand & Mobile Menu */}
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={onToggleMobileMenu}
            className="lg:hidden p-2 text-slate-300 hover:text-white hover:bg-slate-800 rounded-md transition-colors"
            aria-label="Toggle navigation menu"
          >
            <Menu className="w-5 h-5" />
          </button>

          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-md bg-emerald-500/20 border border-emerald-500/40 flex items-center justify-center text-emerald-400 font-bold text-sm tracking-wider">
              LL
            </div>
            <div>
              <div className="flex items-center gap-2">
                <span className="font-semibold text-base tracking-tight text-white">
                  LedgerLine
                </span>
                {isAdmin ? (
                  <span className="text-[10px] font-semibold tracking-wider uppercase px-2 py-0.5 rounded bg-amber-500/20 text-amber-300 border border-amber-500/30">
                    Administrator
                  </span>
                ) : (
                  <span className="text-[10px] font-medium tracking-wide uppercase px-1.5 py-0.5 rounded bg-slate-800 text-slate-400 border border-slate-700">
                    Core Banking
                  </span>
                )}
              </div>
            </div>
          </div>
        </div>

        {/* Center: Live System Status */}
        <div className="hidden md:flex items-center gap-2 px-3 py-1 rounded-full bg-slate-800/80 border border-slate-700/60 text-xs text-slate-300">
          <span
            className={`w-2 h-2 rounded-full ${
              isHealthy ? 'bg-emerald-400 animate-pulse' : 'bg-rose-400'
            }`}
          />
          <Activity className="w-3.5 h-3.5 text-slate-400" />
          <span>{statusText}</span>
        </div>

        {/* Right: Account context, User & Logout */}
        <div className="flex items-center gap-3">
          {/* Customer Account Number Chip */}
          {!isAdmin && account && (
            <div className="hidden sm:flex items-center gap-2 px-3 py-1 bg-slate-800 border border-slate-700 rounded-md text-xs">
              <span className="text-slate-400">Acc:</span>
              <span className="font-tabular text-slate-200 font-medium">
                {account.accountNumber}
              </span>
              <button
                type="button"
                onClick={handleCopyAcc}
                className="text-slate-400 hover:text-white p-0.5 transition-colors cursor-pointer"
                title="Copy Account Number"
                aria-label="Copy Account Number"
              >
                {copied ? <Check className="w-3.5 h-3.5 text-emerald-400" /> : <Copy className="w-3.5 h-3.5" />}
              </button>
              <StatusBadge status={account.status} size="sm" />
            </div>
          )}

          {/* User info */}
          <div className="flex items-center gap-2 text-xs">
            <div className="w-7 h-7 rounded-full bg-slate-800 border border-slate-700 flex items-center justify-center text-slate-300 font-medium">
              {isAdmin ? (
                <ShieldCheck className="w-4 h-4 text-purple-400" />
              ) : (
                <UserIcon className="w-4 h-4 text-slate-300" />
              )}
            </div>
            <div className="hidden xl:block text-left">
              <div className="font-medium text-slate-200 leading-none">
                {user?.fullName || 'User'}
              </div>
              <div className="text-[10px] text-slate-400 leading-none mt-1">
                {user?.email}
              </div>
            </div>
          </div>

          {/* Logout Button */}
          <Button
            variant="ghost"
            size="sm"
            onClick={logout}
            className="text-slate-300 hover:text-rose-300 hover:bg-slate-800/80 px-2.5 h-8 gap-1.5"
            title="Sign out of LedgerLine"
          >
            <LogOut className="w-3.5 h-3.5" />
            <span className="hidden sm:inline text-xs">Sign Out</span>
          </Button>
        </div>
      </div>
    </header>
  );
}
