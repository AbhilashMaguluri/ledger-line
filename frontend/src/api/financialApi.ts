import { apiClient } from './client';
import type {
  CreateDepositRequest,
  DepositResponse,
  ReviewDepositRequest,
  CreateWithdrawalRequest,
  WithdrawalResponse,
  CreateTransferRequest,
  TransferResponse,
  TransactionHistoryResponse,
  TransactionType,
} from '../types/financial';

export const financialApi = {
  // ==========================================
  // DEPOSITS (Live Backend Endpoints)
  // ==========================================

  /**
   * Submit simulated customer deposit request.
   * Backend endpoint: POST /api/deposits
   * Request payload: CreateDepositRequest { accountId, amount, currency, externalReference }
   * Response: ApiResponse<DepositResponse>
   */
  async submitDeposit(params: CreateDepositRequest): Promise<DepositResponse> {
    return apiClient<DepositResponse>('/api/deposits', {
      method: 'POST',
      body: JSON.stringify({
        accountId: params.accountId,
        amount: params.amount,
        currency: params.currency || 'INR',
        externalReference: params.externalReference?.trim() || undefined,
      }),
    });
  },

  /**
   * Customer retrieves their own submitted deposit requests.
   * Backend endpoint: GET /api/deposits/my-deposits
   * Response: ApiResponse<List<DepositResponse>>
   */
  async getMyDeposits(): Promise<DepositResponse[]> {
    return apiClient<DepositResponse[]>('/api/deposits/my-deposits', {
      method: 'GET',
    });
  },

  /**
   * Customer or Admin retrieves a specific deposit by ID.
   * Backend endpoint: GET /api/deposits/{id}
   */
  async getDepositById(depositId: string): Promise<DepositResponse> {
    return apiClient<DepositResponse>(`/api/deposits/${depositId}`, {
      method: 'GET',
    });
  },

  // ==========================================
  // ADMIN DEPOSITS (Live Backend Endpoints)
  // ==========================================

  /**
   * Administrator retrieves all deposit requests across the platform.
   * Backend endpoint: GET /api/admin/deposits
   * Response: ApiResponse<List<DepositResponse>>
   */
  async getAllDepositsForAdmin(): Promise<DepositResponse[]> {
    return apiClient<DepositResponse[]>('/api/admin/deposits', {
      method: 'GET',
    });
  },

  /**
   * Administrator retrieves only pending deposit requests awaiting review.
   * Backend endpoint: GET /api/admin/deposits/pending
   * Response: ApiResponse<List<DepositResponse>>
   */
  async getPendingDepositsForAdmin(): Promise<DepositResponse[]> {
    return apiClient<DepositResponse[]>('/api/admin/deposits/pending', {
      method: 'GET',
    });
  },

  /**
   * Administrator approves a deposit request.
   * Atomically locks account, credits balance, debits SYSTEM_SETTLEMENT,
   * posts double-entry ledger entries, and records audit log.
   * Backend endpoint: POST /api/admin/deposits/{id}/approve
   */
  async approveDeposit(depositId: string): Promise<DepositResponse> {
    return apiClient<DepositResponse>(`/api/admin/deposits/${depositId}/approve`, {
      method: 'POST',
    });
  },

  /**
   * Administrator rejects a deposit request with an optional or mandatory rejection reason.
   * Backend endpoint: POST /api/admin/deposits/{id}/reject
   * Request payload: ReviewDepositRequest { rejectionReason }
   */
  async rejectDeposit(depositId: string, rejectionReason?: string): Promise<DepositResponse> {
    const payload: ReviewDepositRequest = {
      rejectionReason: rejectionReason?.trim() || undefined,
    };
    return apiClient<DepositResponse>(`/api/admin/deposits/${depositId}/reject`, {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  // ==========================================
  // WITHDRAWALS (Live Backend Endpoints)
  // ==========================================

  /**
   * Customer executes an instant withdrawal with pessimistic account row locking.
   * Backend endpoint: POST /api/withdrawals
   * Request payload: CreateWithdrawalRequest { accountId, amount, currency }
   * Response: ApiResponse<WithdrawalResponse>
   */
  async submitWithdrawal(params: CreateWithdrawalRequest): Promise<WithdrawalResponse> {
    return apiClient<WithdrawalResponse>('/api/withdrawals', {
      method: 'POST',
      body: JSON.stringify({
        accountId: params.accountId,
        amount: params.amount,
        currency: params.currency || 'INR',
      }),
    });
  },

  /**
   * Customer retrieves their own withdrawal history.
   * Backend endpoint: GET /api/withdrawals/my-withdrawals
   * Response: ApiResponse<List<WithdrawalResponse>>
   */
  async getMyWithdrawals(): Promise<WithdrawalResponse[]> {
    return apiClient<WithdrawalResponse[]>('/api/withdrawals/my-withdrawals', {
      method: 'GET',
    });
  },

  // ==========================================
  // INTERNAL TRANSFERS (Live Backend Endpoints)
  // ==========================================

  /**
   * Customer executes an internal account-to-account transfer.
   * Backend endpoint: POST /api/transfers
   * Headers: Idempotency-Key: <UUID>
   * Request payload: CreateTransferRequest
   * Response: ApiResponse<TransferResponse>
   */
  async submitTransfer(
    params: CreateTransferRequest,
    idempotencyKey?: string
  ): Promise<TransferResponse> {
    const headers: Record<string, string> = {};
    if (idempotencyKey?.trim()) {
      headers['Idempotency-Key'] = idempotencyKey.trim();
    }

    return apiClient<TransferResponse>('/api/transfers', {
      method: 'POST',
      headers,
      body: JSON.stringify({
        sourceAccountId: params.sourceAccountId,
        destinationAccountId: params.destinationAccountId || null,
        destinationAccountNumber: params.destinationAccountNumber?.trim() || null,
        amount: params.amount,
        currency: params.currency || 'INR',
        description: params.description?.trim() || undefined,
      }),
    });
  },

  // ==========================================
  // CONSOLIDATED TRANSACTION HISTORY (Live Backend Endpoints)
  // ==========================================

  /**
   * Customer retrieves their consolidated primary account transaction history.
   * Backend endpoint: GET /api/transactions/my-transactions?page=0&size=20&type=TRANSFER
   * Response: ApiResponse<List<TransactionHistoryResponse>>
   */
  async getMyTransactions(params?: {
    page?: number;
    size?: number;
    type?: TransactionType;
  }): Promise<TransactionHistoryResponse[]> {
    const query = new URLSearchParams();
    if (params?.page !== undefined) query.set('page', params.page.toString());
    if (params?.size !== undefined) query.set('size', params.size.toString());
    if (params?.type && params.type !== 'INTERNAL_TRANSFER') {
      query.set('type', params.type);
    }

    const queryString = query.toString();
    const endpoint = queryString
      ? `/api/transactions/my-transactions?${queryString}`
      : '/api/transactions/my-transactions';

    return apiClient<TransactionHistoryResponse[]>(endpoint, {
      method: 'GET',
    });
  },

  /**
   * Retrieve transaction history for a specific account with ownership enforcement.
   * Backend endpoint: GET /api/accounts/{id}/transactions?page=0&size=20&type=TRANSFER
   * Response: ApiResponse<List<TransactionHistoryResponse>>
   */
  async getAccountTransactions(
    accountId: string,
    params?: {
      page?: number;
      size?: number;
      type?: TransactionType;
    }
  ): Promise<TransactionHistoryResponse[]> {
    const query = new URLSearchParams();
    if (params?.page !== undefined) query.set('page', params.page.toString());
    if (params?.size !== undefined) query.set('size', params.size.toString());
    if (params?.type && params.type !== 'INTERNAL_TRANSFER') {
      query.set('type', params.type);
    }

    const queryString = query.toString();
    const endpoint = queryString
      ? `/api/accounts/${accountId}/transactions?${queryString}`
      : `/api/accounts/${accountId}/transactions`;

    return apiClient<TransactionHistoryResponse[]>(endpoint, {
      method: 'GET',
    });
  },

  /**
   * Retrieve a specific transaction audit record by ID with ownership enforcement.
   * Backend endpoint: GET /api/transactions/{id}
   * Response: ApiResponse<TransactionHistoryResponse>
   */
  async getTransactionById(transactionId: string): Promise<TransactionHistoryResponse> {
    return apiClient<TransactionHistoryResponse>(`/api/transactions/${transactionId}`, {
      method: 'GET',
    });
  },
};
