export type UserRole = 'ROLE_USER' | 'ROLE_ADMIN';

export type AccountStatus = 'ACTIVE' | 'FROZEN' | 'CLOSED';

export interface UserSummary {
  id: string;
  email: string;
  fullName: string;
  role: UserRole;
}

export interface AccountSummary {
  id: string;
  accountNumber: string;
  balance: number;
  currency: string;
  status: AccountStatus;
}

export interface AuthResponse {
  token: string;
  tokenType: string;
  expiresInMs: number;
  user: UserSummary;
  account: AccountSummary | null;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  email: string;
  password: string;
  fullName: string;
}
