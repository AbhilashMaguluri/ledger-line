import { apiClient } from './client';
import type { UserSummary, AccountSummary } from '../types/auth';

export const adminApi = {
  async getAllUsers(): Promise<UserSummary[]> {
    return apiClient<UserSummary[]>('/api/admin/users', {
      method: 'GET',
    });
  },

  async getAllAccounts(): Promise<AccountSummary[]> {
    return apiClient<AccountSummary[]>('/api/admin/accounts', {
      method: 'GET',
    });
  },
};
