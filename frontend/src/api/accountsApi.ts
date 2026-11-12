import { apiClient } from './client';
import type { AccountSummary } from '../types/auth';

export const accountsApi = {
  async getMyAccount(): Promise<AccountSummary> {
    return apiClient<AccountSummary>('/api/accounts/my-account', {
      method: 'GET',
    });
  },

  async getAccountById(accountId: string): Promise<AccountSummary> {
    return apiClient<AccountSummary>(`/api/accounts/${accountId}`, {
      method: 'GET',
    });
  },
};
