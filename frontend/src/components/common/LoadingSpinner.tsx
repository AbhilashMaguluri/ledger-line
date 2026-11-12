import { cn } from '../../utils/cn';
import { Loader2 } from 'lucide-react';

export interface LoadingSpinnerProps {
  size?: 'sm' | 'md' | 'lg';
  className?: string;
  message?: string;
}

export function LoadingSpinner({ size = 'md', className, message }: LoadingSpinnerProps) {
  const sizeClasses = {
    sm: 'w-4 h-4',
    md: 'w-6 h-6',
    lg: 'w-8 h-8',
  };

  return (
    <div
      role="status"
      className={cn('inline-flex flex-col items-center justify-center gap-2', className)}
    >
      <Loader2
        className={cn('animate-spin text-slate-600', sizeClasses[size])}
        aria-hidden="true"
      />
      {message && <span className="text-xs text-slate-500 font-medium">{message}</span>}
      <span className="sr-only">Loading...</span>
    </div>
  );
}

export function Skeleton({ className, ...props }: React.HTMLAttributes<HTMLDivElement>) {
  return (
    <div
      className={cn('animate-pulse rounded bg-slate-200/80', className)}
      {...props}
    />
  );
}
