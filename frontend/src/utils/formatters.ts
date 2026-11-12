/**
 * Financial and Date Formatters strictly adhering to FRONTEND_UIUX.md
 */

/**
 * Formats a monetary amount in Indian Rupees (INR) with standard 2 decimal places.
 * Example: 125000.5 -> "₹1,25,000.50"
 */
export function formatINR(amount: number | string | null | undefined): string {
  if (amount === null || amount === undefined || amount === '') {
    return '₹0.00';
  }
  const numeric = typeof amount === 'string' ? parseFloat(amount) : amount;
  if (isNaN(numeric)) {
    return '₹0.00';
  }
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency: 'INR',
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(numeric);
}

/**
 * Formats an ISO date string into human-readable timestamp.
 * Example: "2026-11-11T13:45:00Z" -> "11 Nov 2026, 07:15 PM"
 */
export function formatDateTime(isoString: string | null | undefined): string {
  if (!isoString) return '—';
  try {
    const d = new Date(isoString);
    if (isNaN(d.getTime())) return '—';
    return new Intl.DateTimeFormat('en-IN', {
      day: '2-digit',
      month: 'short',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
      hour12: true,
    }).format(d);
  } catch {
    return '—';
  }
}

/**
 * Formats an account number for clean scanning without altering underlying identifier.
 */
export function formatAccountNumber(accNo: string | null | undefined): string {
  if (!accNo) return '—';
  return accNo.trim();
}

/**
 * Generates a client-side RFC4122 v4 UUID for financial idempotency keys.
 */
export function generateIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && crypto.randomUUID) {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}
