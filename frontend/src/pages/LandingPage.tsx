import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { Button } from '../components/common/Button';
import { Card, CardContent } from '../components/common/Card';
import {
  ShieldCheck,
  Scale,
  Lock,
  Layers,
  ArrowRight,
  CheckCircle,
} from 'lucide-react';

export function LandingPage() {
  const { isAuthenticated, isAdmin } = useAuth();

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col font-sans selection:bg-slate-900 selection:text-white">
      {/* Top Header */}
      <header className="border-b border-slate-200 bg-white">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-16 flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-8 h-8 rounded-md bg-slate-900 flex items-center justify-center text-white font-bold text-sm tracking-wider">
              LL
            </div>
            <span className="font-semibold text-lg tracking-tight text-slate-900">
              LedgerLine
            </span>
          </div>

          <div className="flex items-center gap-3">
            {isAuthenticated ? (
              <Link to={isAdmin ? '/admin/dashboard' : '/app/dashboard'}>
                <Button size="sm" rightIcon={<ArrowRight className="w-3.5 h-3.5" />}>
                  Go to Dashboard
                </Button>
              </Link>
            ) : (
              <>
                <Link to="/login">
                  <Button variant="ghost" size="sm">
                    Sign In
                  </Button>
                </Link>
                <Link to="/register">
                  <Button size="sm">
                    Open Account
                  </Button>
                </Link>
              </>
            )}
          </div>
        </div>
      </header>

      {/* Hero Section */}
      <section className="py-16 sm:py-24 px-4 sm:px-6 lg:px-8 max-w-5xl mx-auto text-center">
        <div className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-slate-100 border border-slate-200 text-xs text-slate-700 font-medium mb-6">
          <ShieldCheck className="w-3.5 h-3.5 text-emerald-600" />
          <span>Snovasys Fresher Hiring Challenge 2026</span>
        </div>

        <h1 className="text-3xl sm:text-5xl font-extrabold text-slate-900 tracking-tight leading-tight sm:leading-tight">
          Precision Financial Ledger & Core Money Platform
        </h1>

        <p className="mt-5 text-base sm:text-lg text-slate-600 max-w-2xl mx-auto leading-relaxed">
          LedgerLine provides double-entry accounting guarantees, strict concurrency controls,
          idempotency protection, and role-based authorisation for simulated personal money management.
        </p>

        <div className="mt-8 flex flex-wrap items-center justify-center gap-3">
          {isAuthenticated ? (
            <Link to={isAdmin ? '/admin/dashboard' : '/app/dashboard'}>
              <Button size="lg" rightIcon={<ArrowRight className="w-4 h-4" />}>
                Access Platform
              </Button>
            </Link>
          ) : (
            <>
              <Link to="/register">
                <Button size="lg" rightIcon={<ArrowRight className="w-4 h-4" />}>
                  Create Free Account
                </Button>
              </Link>
              <Link to="/login">
                <Button variant="outline" size="lg">
                  Sign In with Credentials
                </Button>
              </Link>
            </>
          )}
        </div>
      </section>

      {/* Core Architectural Guarantees Grid */}
      <section className="py-12 bg-white border-y border-slate-200">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="text-center max-w-xl mx-auto mb-10">
            <h2 className="text-xl font-bold text-slate-900 tracking-tight">
              Built on Financial Rigour
            </h2>
            <p className="text-xs sm:text-sm text-slate-500 mt-1">
              Deterministic transaction safety implemented in modular Java 21 and Spring Boot.
            </p>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 gap-6">
            <Card className="border-slate-200 shadow-2xs">
              <CardContent className="p-5">
                <div className="w-9 h-9 rounded-md bg-emerald-50 text-emerald-700 flex items-center justify-center mb-4">
                  <Scale className="w-5 h-5" />
                </div>
                <h3 className="font-semibold text-sm text-slate-900 mb-1.5">
                  Double-Entry Ledger
                </h3>
                <p className="text-xs text-slate-600 leading-relaxed">
                  Every financial event balances debit and credit entries. The System Settlement account maintains total monetary equilibrium.
                </p>
              </CardContent>
            </Card>

            <Card className="border-slate-200 shadow-2xs">
              <CardContent className="p-5">
                <div className="w-9 h-9 rounded-md bg-sky-50 text-sky-700 flex items-center justify-center mb-4">
                  <Lock className="w-5 h-5" />
                </div>
                <h3 className="font-semibold text-sm text-slate-900 mb-1.5">
                  Pessimistic Concurrency
                </h3>
                <p className="text-xs text-slate-600 leading-relaxed">
                  Row-level database locks ensure concurrent withdrawals and transfers never overdraft an account or produce race conditions.
                </p>
              </CardContent>
            </Card>

            <Card className="border-slate-200 shadow-2xs">
              <CardContent className="p-5">
                <div className="w-9 h-9 rounded-md bg-purple-50 text-purple-700 flex items-center justify-center mb-4">
                  <Layers className="w-5 h-5" />
                </div>
                <h3 className="font-semibold text-sm text-slate-900 mb-1.5">
                  Idempotent Execution
                </h3>
                <p className="text-xs text-slate-600 leading-relaxed">
                  Network retries and lost HTTP responses are shielded by persistent idempotency keys, preventing duplicate financial transactions.
                </p>
              </CardContent>
            </Card>

            <Card className="border-slate-200 shadow-2xs">
              <CardContent className="p-5">
                <div className="w-9 h-9 rounded-md bg-amber-50 text-amber-700 flex items-center justify-center mb-4">
                  <ShieldCheck className="w-5 h-5" />
                </div>
                <h3 className="font-semibold text-sm text-slate-900 mb-1.5">
                  RBAC & Ownership
                </h3>
                <p className="text-xs text-slate-600 leading-relaxed">
                  Stateless JWT authentication paired with strict ownership checks ensures customers can only manipulate their authorized accounts.
                </p>
              </CardContent>
            </Card>
          </div>
        </div>
      </section>

      {/* Specifications list */}
      <section className="py-12 max-w-4xl mx-auto px-4 sm:px-6 lg:px-8">
        <h3 className="text-sm font-semibold uppercase tracking-wider text-slate-400 text-center mb-6">
          Compliance & Workflow Capabilities
        </h3>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 text-xs text-slate-700">
          <div className="flex items-center gap-2.5 p-3 rounded-md bg-white border border-slate-200">
            <CheckCircle className="w-4 h-4 text-emerald-600 shrink-0" />
            <span>Public registration auto-provisions active ₹0.00 account</span>
          </div>
          <div className="flex items-center gap-2.5 p-3 rounded-md bg-white border border-slate-200">
            <CheckCircle className="w-4 h-4 text-emerald-600 shrink-0" />
            <span>Simulated deposits with administrative review queue</span>
          </div>
          <div className="flex items-center gap-2.5 p-3 rounded-md bg-white border border-slate-200">
            <CheckCircle className="w-4 h-4 text-emerald-600 shrink-0" />
            <span>Instant withdrawals with strict zero-overdraft checks</span>
          </div>
          <div className="flex items-center gap-2.5 p-3 rounded-md bg-white border border-slate-200">
            <CheckCircle className="w-4 h-4 text-emerald-600 shrink-0" />
            <span>Internal account transfers with atomic debit/credit</span>
          </div>
        </div>
      </section>

      {/* Footer */}
      <footer className="mt-auto border-t border-slate-200 bg-white py-6 text-center text-xs text-slate-500">
        <div className="max-w-7xl mx-auto px-4 flex flex-col sm:flex-row items-center justify-between gap-3">
          <span>LedgerLine — Personal Financial Ledger Platform</span>
          <span>Snovasys Fresher Hiring Challenge 2026</span>
        </div>
      </footer>
    </div>
  );
}
