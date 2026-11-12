import React, { createContext, useContext, useState, useEffect, useCallback } from 'react';
import { authApi } from '../api/authApi';

interface HealthContextType {
  isHealthy: boolean;
  statusText: string;
  lastChecked: Date | null;
  checkHealth: () => Promise<void>;
}

const HealthContext = createContext<HealthContextType | undefined>(undefined);

export function HealthProvider({ children }: { children: React.ReactNode }) {
  const [isHealthy, setIsHealthy] = useState<boolean>(true);
  const [statusText, setStatusText] = useState<string>('Checking...');
  const [lastChecked, setLastChecked] = useState<Date | null>(null);

  const checkHealth = useCallback(async () => {
    try {
      const res = await authApi.checkHealth();
      if (res && res.status === 'UP') {
        setIsHealthy(true);
        setStatusText('Core System Online');
      } else {
        setIsHealthy(false);
        setStatusText('Service Degraded');
      }
      setLastChecked(new Date());
    } catch {
      setIsHealthy(false);
      setStatusText('Backend Disconnected');
      setLastChecked(new Date());
    }
  }, []);

  useEffect(() => {
    checkHealth();
    const interval = setInterval(checkHealth, 45000); // 45s interval
    return () => clearInterval(interval);
  }, [checkHealth]);

  return (
    <HealthContext.Provider value={{ isHealthy, statusText, lastChecked, checkHealth }}>
      {children}
    </HealthContext.Provider>
  );
}

export function useHealth(): HealthContextType {
  const context = useContext(HealthContext);
  if (!context) {
    throw new Error('useHealth must be used within a HealthProvider');
  }
  return context;
}
