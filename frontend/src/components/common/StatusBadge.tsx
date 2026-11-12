import { cn } from '../../utils/cn';

export type BadgeStatus =
  | 'ACTIVE'
  | 'FROZEN'
  | 'CLOSED'
  | 'PENDING'
  | 'PROCESSING'
  | 'COMPLETED'
  | 'APPROVED'
  | 'REJECTED'
  | 'FAILED'
  | 'ROLE_ADMIN'
  | 'ROLE_USER';

export interface StatusBadgeProps {
  status: BadgeStatus | string;
  className?: string;
  size?: 'sm' | 'md';
}

export function StatusBadge({ status, className, size = 'md' }: StatusBadgeProps) {
  const norm = (status || '').toUpperCase();

  const styles: Record<string, string> = {
    ACTIVE: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    APPROVED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    COMPLETED: 'bg-emerald-50 text-emerald-700 border-emerald-200',

    PENDING: 'bg-amber-50 text-amber-700 border-amber-200',
    PROCESSING: 'bg-sky-50 text-sky-700 border-sky-200',

    REJECTED: 'bg-rose-50 text-rose-700 border-rose-200',
    FAILED: 'bg-rose-50 text-rose-700 border-rose-200',
    FROZEN: 'bg-rose-50 text-rose-700 border-rose-200',

    CLOSED: 'bg-slate-100 text-slate-600 border-slate-200',

    ROLE_ADMIN: 'bg-purple-50 text-purple-700 border-purple-200 font-semibold',
    ROLE_USER: 'bg-slate-100 text-slate-700 border-slate-200',
  };

  const defaultStyle = 'bg-slate-100 text-slate-700 border-slate-200';
  const colorClass = styles[norm] || defaultStyle;

  const sizeClasses = {
    sm: 'text-[11px] px-1.5 py-0.5 leading-none',
    md: 'text-xs px-2.5 py-1 leading-normal',
  };

  const label = norm.startsWith('ROLE_') ? norm.replace('ROLE_', '') : norm;

  return (
    <span
      className={cn(
        'inline-flex items-center font-medium rounded-full border tracking-wide uppercase',
        sizeClasses[size],
        colorClass,
        className
      )}
    >
      <span className="w-1.5 h-1.5 rounded-full mr-1.5 shrink-0 bg-current opacity-80" />
      {label}
    </span>
  );
}
