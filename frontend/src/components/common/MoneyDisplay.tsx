import { cn } from '../../utils/cn';
import { formatINR } from '../../utils/formatters';

export interface MoneyDisplayProps {
  amount: number | string | null | undefined;
  type?: 'credit' | 'debit' | 'neutral';
  size?: 'sm' | 'md' | 'lg' | 'xl' | '2xl';
  className?: string;
  showSign?: boolean;
}

export function MoneyDisplay({
  amount,
  type = 'neutral',
  size = 'md',
  className,
  showSign = false,
}: MoneyDisplayProps) {
  const numeric = typeof amount === 'string' ? parseFloat(amount) : Number(amount ?? 0);
  const formatted = formatINR(Math.abs(numeric));

  const sizeClasses = {
    sm: 'text-xs',
    md: 'text-sm font-medium',
    lg: 'text-lg font-semibold',
    xl: 'text-2xl font-bold tracking-tight',
    '2xl': 'text-3xl font-extrabold tracking-tight',
  };

  const typeClasses = {
    neutral: 'text-slate-900',
    credit: 'text-emerald-700',
    debit: 'text-rose-700',
  };

  const sign = showSign
    ? type === 'credit' || numeric > 0
      ? '+'
      : type === 'debit' || numeric < 0
      ? '-'
      : ''
    : '';

  return (
    <span
      className={cn(
        'font-tabular inline-flex items-baseline',
        sizeClasses[size],
        typeClasses[type],
        className
      )}
    >
      {sign && <span className="mr-0.5">{sign}</span>}
      <span>{formatted}</span>
    </span>
  );
}
