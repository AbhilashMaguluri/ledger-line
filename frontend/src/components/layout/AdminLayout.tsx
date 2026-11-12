import { useState } from 'react';
import { Outlet } from 'react-router-dom';
import { Navbar } from './Navbar';
import { Sidebar } from './Sidebar';
import { Shield, Database } from 'lucide-react';

export function AdminLayout() {
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col font-sans">
      <Navbar onToggleMobileMenu={() => setMobileMenuOpen(true)} />

      {/* Admin Notice Banner */}
      <div className="bg-slate-900 border-b border-slate-800 text-slate-300 px-4 py-2 text-xs flex items-center justify-between">
        <div className="max-w-7xl mx-auto w-full flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Shield className="w-3.5 h-3.5 text-amber-400" />
            <span className="font-semibold text-white">Administrative Portal</span>
            <span className="text-slate-500">|</span>
            <span className="text-slate-400 hidden sm:inline">
              Authorised administrative operations and compliance inspection
            </span>
          </div>
          <div className="flex items-center gap-1.5 text-[11px] text-slate-400">
            <Database className="w-3 h-3 text-emerald-400" />
            <span>Clearing Account: <strong className="text-slate-200 font-mono">SYSTEM_SETTLEMENT</strong></span>
          </div>
        </div>
      </div>

      <div className="flex-1 max-w-7xl w-full mx-auto flex">
        <Sidebar
          isMobileOpen={mobileMenuOpen}
          onCloseMobile={() => setMobileMenuOpen(false)}
        />
        <main className="flex-1 p-4 sm:p-6 lg:p-8 min-w-0 overflow-y-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
