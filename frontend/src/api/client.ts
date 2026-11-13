import type { ApiResponse } from '../types/api';

const TOKEN_KEY = 'ledgerline_token';
const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/+$/, '');

export function getStoredToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setStoredToken(token: string): void {
  localStorage.setItem(TOKEN_KEY, token);
}

export function removeStoredToken(): void {
  localStorage.removeItem(TOKEN_KEY);
}

interface RequestOptions extends RequestInit {
  requiresAuth?: boolean;
}

export async function apiClient<T>(
  endpoint: string,
  options: RequestOptions = {}
): Promise<T> {
  const { requiresAuth = true, headers = {}, ...restOptions } = options;

  const requestHeaders: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(headers as Record<string, string>),
  };

  if (requiresAuth) {
    const token = getStoredToken();
    if (token) {
      requestHeaders['Authorization'] = `Bearer ${token}`;
    }
  }

  // Ensure leading slash and prepend optional API base URL for cloud deployment
  const cleanEndpoint = endpoint.startsWith('/') ? endpoint : `/${endpoint}`;
  const url = API_BASE_URL ? `${API_BASE_URL}${cleanEndpoint}` : cleanEndpoint;

  try {
    const response = await fetch(url, {
      headers: requestHeaders,
      ...restOptions,
    });

    // Check if token expired or invalid
    if (response.status === 401) {
      removeStoredToken();
      // Notify window if not already on login page
      if (!window.location.pathname.startsWith('/login') && !window.location.pathname.startsWith('/register')) {
        window.dispatchEvent(new CustomEvent('ledgerline:auth-expired'));
      }
    }

    let responseData: ApiResponse<T>;
    try {
      responseData = await response.json();
    } catch {
      if (!response.ok) {
        throw new Error(`Server returned HTTP ${response.status}: ${response.statusText}`);
      }
      throw new Error('Received non-JSON response from server');
    }

    if (!response.ok || !responseData.success) {
      const errorMessage = responseData?.message || `Request failed with HTTP ${response.status}`;
      throw new Error(errorMessage);
    }

    return responseData.data;
  } catch (error: unknown) {
    if (error instanceof Error) {
      throw error;
    }
    throw new Error('An unexpected network error occurred');
  }
}
