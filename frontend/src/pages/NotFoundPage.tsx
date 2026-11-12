import { Link } from 'react-router-dom';
import { Button } from '../components/common/Button';
import { Home, ArrowLeft } from 'lucide-react';

export function NotFoundPage() {
  return (
    <div className="min-h-screen bg-slate-50 flex flex-col items-center justify-center p-4 text-center font-sans">
      <div className="w-12 h-12 rounded-full bg-slate-100 flex items-center justify-center text-slate-500 mb-4 font-bold text-lg font-mono">
        404
      </div>
      <h1 className="text-xl font-bold text-slate-900 tracking-tight">
        Screen Not Found
      </h1>
      <p className="mt-1 text-xs text-slate-500 max-w-sm mb-6 leading-relaxed">
        The requested LedgerLine path does not exist or you may not have authorization to view it.
      </p>
      <div className="flex items-center gap-3">
        <Link to="/">
          <Button variant="outline" size="sm" leftIcon={<Home className="w-3.5 h-3.5" />}>
            Home
          </Button>
        </Link>
        <Link to="/app/dashboard">
          <Button size="sm" leftIcon={<ArrowLeft className="w-3.5 h-3.5" />}>
            Dashboard
          </Button>
        </Link>
      </div>
    </div>
  );
}
