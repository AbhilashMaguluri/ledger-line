export type TransactionType = 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER' | 'INTERNAL_TRANSFER';
export type TransactionStatus = 'PENDING' | 'PROCESSING' | 'COMPLETED' | 'FAILED' | 'REJECTED';
export type TransactionDirection = 'DEBIT' | 'CREDIT';
export type DepositStatus = 'PENDING' | 'APPROVED' | 'REJECTED';
export type WithdrawalStatus = 'PENDING' | 'COMPLETED' | 'FAILED';

// --- Live Backend DTO Interfaces: Deposits ---

export interface CreateDepositRequest {
  accountId: string;
  amount: number;
  currency?: string;
  externalReference?: string;
}

export interface DepositResponse {
  id: string;
  accountId: string;
  accountNumber: string;
  transactionId?: string;
  transactionReference?: string;
  amount: number;
  currency: string;
  externalReference?: string;
  status: DepositStatus;
  rejectionReason?: string;
  requestedByUserId?: string;
  reviewedByUserId?: string;
  createdAt: string;
  reviewedAt?: string;
}

export interface ReviewDepositRequest {
  rejectionReason?: string;
}

// --- Live Backend DTO Interfaces: Withdrawals ---

export interface CreateWithdrawalRequest {
  accountId: string;
  amount: number;
  currency?: string;
}

export interface WithdrawalResponse {
  id: string;
  accountId: string;
  accountNumber: string;
  transactionId?: string;
  transactionReference?: string;
  amount: number;
  currency: string;
  status: WithdrawalStatus;
  requestedByUserId?: string;
  createdAt: string;
}

// --- Live Backend DTO Interfaces: Internal Transfers ---

export interface CreateTransferRequest {
  sourceAccountId: string;
  destinationAccountId?: string | null;
  destinationAccountNumber?: string | null;
  amount: number;
  currency?: string;
  description?: string;
  idempotencyKey?: string;
}

export interface TransferResponse {
  id: string;
  referenceNumber: string;
  sourceAccountId: string;
  sourceAccountNumber: string;
  destinationAccountId: string;
  destinationAccountNumber: string;
  amount: number;
  currency: string;
  status: string;
  description?: string;
  createdAt: string;
  completedAt?: string;
}

// --- Live Backend DTO Interfaces: Consolidated Transaction History ---

export interface TransactionHistoryResponse {
  id: string;
  referenceNumber: string;
  transactionType: TransactionType;
  direction: TransactionDirection;
  amount: number;
  currency: string;
  status: string;
  description?: string;
  sourceAccountId?: string | null;
  sourceAccountNumber?: string | null;
  destinationAccountId?: string | null;
  destinationAccountNumber?: string | null;
  counterparty?: string | null;
  createdAt: string;
  completedAt?: string | null;
}

// Legacy alias to preserve backwards compatibility if referenced
export type TransferRequest = CreateTransferRequest;
export type FinancialTransactionItem = TransactionHistoryResponse;
