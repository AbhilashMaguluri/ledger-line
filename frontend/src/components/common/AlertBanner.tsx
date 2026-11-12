import React from 'react';
import { cn } from '../../utils/cn';
import { AlertCircle, CheckCircle2, AlertTriangle, Info, X } from 'lucide-react';

export interface AlertBannerProps {
  type?: 'error' | 'success' | 'warning' | 'info';
  title?: string;
  message: React.ReactNode;
  onDismiss?: () => void;
  className?: string;
}

export function AlertBanner({
  type = 'info',
  title,
  message,
  onDismiss,
  className,
}: AlertBannerProps) {
  const configs = {
    error: {
      container: 'bg-rose-50 border-rose-200 text-rose-900',
      icon: <AlertCircle className="w-4 h-4 text-rose-600 shrink-0 mt-0.5" aria-hidden="true" />,
      closeBtn: 'text-rose-700 hover:bg-rose-100',
    },
    success: {
      container: 'bg-emerald-50 border-emerald-200 text-emerald-900',
      icon: <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0 mt-0.5" aria-hidden="true" />,
      closeBtn: 'text-emerald-700 hover:bg-emerald-100',
    },
    warning: {
      container: 'bg-amber-50 border-amber-200 text-amber-900',
      icon: <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0 mt-0.5" aria-hidden="true" />,
      closeBtn: 'text-amber-700 hover:bg-amber-100',
    },
    info: {
      container: 'bg-slate-50 border-slate-200 text-slate-800',
      icon: <Info className="w-4 h-4 text-slate-600 shrink-0 mt-0.5" aria-hidden="true" />,
      closeBtn: 'text-slate-700 hover:bg-slate-200',
    },
  };

  const current = configs[type];

  return (
    <div
      role="alert"
      className={cn(
        'border rounded-md p-3.5 flex items-start gap-3 text-xs leading-relaxed transition-all shadow-2xs',
        current.container,
        className
      )}
    >
      {current.icon}
      <div className="flex-1">
        {title && <h5 className="font-semibold text-xs mb-0.5">{title}</h5>}
        <div>{message}</div>
      </div>
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          className={cn('rounded p-1 transition-colors cursor-pointer', current.closeBtn)}
          aria-label="Dismiss alert"
        >
          <X className="w-3.5 h-3.5" />
        </button>
      )}
    </div>
  );
}
