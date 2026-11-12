import { apiClient, setStoredToken, removeStoredToken } from './client';
import type { AuthResponse, LoginRequest, RegisterRequest } from '../types/auth';

export const authApi = {
  async register(data: RegisterRequest): Promise<AuthResponse> {
    const res = await apiClient<AuthResponse>('/api/auth/register', {
      method: 'POST',
      body: JSON.stringify(data),
      requiresAuth: false,
    });
    if (res.token) {
      setStoredToken(res.token);
    }
    return res;
  },

  async login(credentials: LoginRequest): Promise<AuthResponse> {
    const res = await apiClient<AuthResponse>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify(credentials),
      requiresAuth: false,
    });
    if (res.token) {
      setStoredToken(res.token);
    }
    return res;
  },

  logout(): void {
    removeStoredToken();
  },

  async checkHealth(): Promise<{ status: string; service?: string; timestamp?: string }> {
    const res = await fetch('/api/health');
    if (!res.ok) {
      throw new Error(`Health check returned HTTP ${res.status}`);
    }
    return res.json();
  },
};
