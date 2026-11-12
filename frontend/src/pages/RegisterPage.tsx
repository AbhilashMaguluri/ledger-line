import React, { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { Card, CardContent } from '../components/common/Card';
import { InputField } from '../components/common/InputField';
import { Button } from '../components/common/Button';
import { AlertBanner } from '../components/common/AlertBanner';
import { User, Mail, Lock, ArrowRight, Info } from 'lucide-react';

export function RegisterPage() {
  const navigate = useNavigate();
  const { register } = useAuth();

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);

    if (!fullName.trim()) {
      setErrorMessage('Please provide your full legal name.');
      return;
    }
    if (!email.trim()) {
      setErrorMessage('Please provide a valid email address.');
      return;
    }
    if (password.length < 8) {
      setErrorMessage('Password must be at least 8 characters in length.');
      return;
    }

    setIsLoading(true);
    try {
      await register(email.trim(), password, fullName.trim());
      navigate('/app/dashboard', { replace: true });
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Registration failed. Email may already be in use.';
      setErrorMessage(msg);
    } finally {
      setIsLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col justify-center py-12 sm:px-6 lg:px-8 font-sans">
      <div className="sm:mx-auto sm:w-full sm:max-w-md text-center">
        <Link to="/" className="inline-flex items-center gap-2.5 mb-4 group">
          <div className="w-9 h-9 rounded-md bg-slate-900 flex items-center justify-center text-white font-bold text-sm tracking-wider group-hover:bg-slate-800 transition-colors">
            LL
          </div>
          <span className="font-semibold text-xl tracking-tight text-slate-900">
            LedgerLine
          </span>
        </Link>
        <h2 className="text-xl font-bold text-slate-900 tracking-tight">
          Create Customer Account
        </h2>
        <p className="mt-1 text-xs text-slate-500">
          Open a personal financial ledger account with automatic zero-balance initialization.
        </p>
      </div>

      <div className="mt-6 sm:mx-auto sm:w-full sm:max-w-md px-4 sm:px-0">
        <Card className="shadow-xs border-slate-200">
          <CardContent className="p-6">
            {/* Informational banner about auto-provisioned ₹0.00 account */}
            <div className="mb-5 p-3 rounded-md bg-sky-50 border border-sky-100 flex items-start gap-2.5 text-xs text-sky-800">
              <Info className="w-4 h-4 text-sky-600 shrink-0 mt-0.5" />
              <div className="leading-relaxed">
                <span className="font-semibold">Automatic Account Provisioning:</span>
                <p className="mt-0.5 text-sky-700">
                  Upon registration, an active operational account with starting balance <strong className="font-mono">₹0.00</strong> will be generated for you.
                </p>
              </div>
            </div>

            {errorMessage && (
              <AlertBanner
                type="error"
                message={errorMessage}
                onDismiss={() => setErrorMessage(null)}
                className="mb-5"
              />
            )}

            <form onSubmit={handleSubmit} className="space-y-4">
              <InputField
                label="Full Legal Name"
                type="text"
                placeholder="Jane Customer"
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                required
                autoComplete="name"
                leftElement={<User className="w-4 h-4" />}
              />

              <InputField
                label="Email Address"
                type="email"
                placeholder="jane@example.com"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
                autoComplete="email"
                leftElement={<Mail className="w-4 h-4" />}
              />

              <InputField
                label="Password"
                type="password"
                placeholder="Minimum 8 characters"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
                helperText="Must contain at least 8 characters"
                autoComplete="new-password"
                leftElement={<Lock className="w-4 h-4" />}
              />

              <Button
                type="submit"
                className="w-full mt-2"
                isLoading={isLoading}
                rightIcon={<ArrowRight className="w-4 h-4" />}
              >
                Create Account & Open Ledger
              </Button>
            </form>

            <div className="mt-5 text-center text-xs text-slate-500">
              Already have an account?{' '}
              <Link
                to="/login"
                className="font-semibold text-slate-900 hover:underline"
              >
                Sign In
              </Link>
            </div>
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
