import React, { createContext, useContext, useState, useEffect, useCallback } from 'react';
import type { UserSummary, AccountSummary, UserRole } from '../types/auth';
import { authApi } from '../api/authApi';
import { accountsApi } from '../api/accountsApi';
import { getStoredToken } from '../api/client';

interface AuthContextType {
  user: UserSummary | null;
  account: AccountSummary | null;
  token: string | null;
  isLoading: boolean;
  isAuthenticated: boolean;
  isAdmin: boolean;
  login: (email: string, password: string) => Promise<void>;
  register: (email: string, password: string, fullName: string) => Promise<void>;
  logout: () => void;
  refreshAccount: () => Promise<void>;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

const USER_STORAGE_KEY = 'ledgerline_user';
const ACCOUNT_STORAGE_KEY = 'ledgerline_account';

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [token, setToken] = useState<string | null>(getStoredToken());
  const [user, setUser] = useState<UserSummary | null>(() => {
    try {
      const stored = localStorage.getItem(USER_STORAGE_KEY);
      return stored ? JSON.parse(stored) : null;
    } catch {
      return null;
    }
  });
  const [account, setAccount] = useState<AccountSummary | null>(() => {
    try {
      const stored = localStorage.getItem(ACCOUNT_STORAGE_KEY);
      return stored ? JSON.parse(stored) : null;
    } catch {
      return null;
    }
  });
  const [isLoading, setIsLoading] = useState<boolean>(true);

  const logout = useCallback(() => {
    authApi.logout();
    setToken(null);
    setUser(null);
    setAccount(null);
    localStorage.removeItem(USER_STORAGE_KEY);
    localStorage.removeItem(ACCOUNT_STORAGE_KEY);
  }, []);

  const refreshAccount = useCallback(async () => {
    if (!token || user?.role === 'ROLE_ADMIN') return;
    try {
      const latestAccount = await accountsApi.getMyAccount();
      setAccount(latestAccount);
      localStorage.setItem(ACCOUNT_STORAGE_KEY, JSON.stringify(latestAccount));
    } catch (err) {
      console.warn('Failed to refresh primary account details:', err);
    }
  }, [token, user]);

  // Handle session initialization
  useEffect(() => {
    async function initSession() {
      const storedToken = getStoredToken();
      if (!storedToken) {
        setIsLoading(false);
        return;
      }

      setToken(storedToken);

      // If user is a customer, verify and refresh account from backend
      try {
        if (user && user.role === 'ROLE_USER') {
          const freshAccount = await accountsApi.getMyAccount();
          setAccount(freshAccount);
          localStorage.setItem(ACCOUNT_STORAGE_KEY, JSON.stringify(freshAccount));
        }
      } catch (err) {
        // If 401 or token expired, log out
        console.warn('Token validation failed on start:', err);
      } finally {
        setIsLoading(false);
      }
    }

    initSession();

    // Listen for global auth expired events
    function onAuthExpired() {
      logout();
    }
    window.addEventListener('ledgerline:auth-expired', onAuthExpired);
    return () => {
      window.removeEventListener('ledgerline:auth-expired', onAuthExpired);
    };
  }, [logout, user]);

  const login = async (email: string, password: string) => {
    setIsLoading(true);
    try {
      const res = await authApi.login({ email, password });
      setToken(res.token);
      setUser(res.user);
      localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(res.user));

      if (res.account) {
        setAccount(res.account);
        localStorage.setItem(ACCOUNT_STORAGE_KEY, JSON.stringify(res.account));
      } else {
        setAccount(null);
        localStorage.removeItem(ACCOUNT_STORAGE_KEY);
      }
    } finally {
      setIsLoading(false);
    }
  };

  const register = async (email: string, password: string, fullName: string) => {
    setIsLoading(true);
    try {
      const res = await authApi.register({ email, password, fullName });
      setToken(res.token);
      setUser(res.user);
      localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(res.user));

      if (res.account) {
        setAccount(res.account);
        localStorage.setItem(ACCOUNT_STORAGE_KEY, JSON.stringify(res.account));
      } else {
        setAccount(null);
        localStorage.removeItem(ACCOUNT_STORAGE_KEY);
      }
    } finally {
      setIsLoading(false);
    }
  };

  const isAuthenticated = !!token && !!user;
  const isAdmin = user?.role === ('ROLE_ADMIN' as UserRole);

  return (
    <AuthContext.Provider
      value={{
        user,
        account,
        token,
        isLoading,
        isAuthenticated,
        isAdmin,
        login,
        register,
        logout,
        refreshAccount,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextType {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
}
