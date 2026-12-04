import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { ApiError, basicAuthorization, onUnauthorized, setCredentials } from '../api/client';
import { authApi } from '../api/endpoints';

type AuthContextValue = {
  username: string | null;
  roles: string[];
  isAdmin: boolean;
  login: (username: string, password: string) => Promise<void>;
  logout: () => void;
};

const AuthContext = createContext<AuthContextValue | null>(null);

/**
 * Exposes who is signed in. The credentials themselves stay inside the API client.
 * Hiding buttons by role is a convenience: the API enforces every permission.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [username, setUsername] = useState<string | null>(null);
  const [roles, setRoles] = useState<string[]>([]);

  const logout = useCallback(() => {
    setCredentials(null);
    setUsername(null);
    setRoles([]);
  }, []);

  useEffect(() => {
    onUnauthorized(logout);
    return () => onUnauthorized(null);
  }, [logout]);

  const login = useCallback(async (user: string, password: string) => {
    const header = basicAuthorization(user, password);
    try {
      const profile = await authApi.me(header);
      setCredentials(header);
      setUsername(profile.username);
      setRoles(profile.roles);
    } catch (failure) {
      if (failure instanceof ApiError && failure.status === 401) {
        throw new Error('Usuario o contraseña incorrectos.');
      }
      if (failure instanceof ApiError) {
        throw new Error(`No se pudo iniciar sesión (HTTP ${failure.status}).`);
      }
      throw new Error('No se pudo conectar con la API. Comprueba que esté arrancada.');
    }
  }, []);

  const value = useMemo(() => ({
    username, roles, isAdmin: roles.includes('ADMIN'), login, logout,
  }), [username, roles, login, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth must be used within AuthProvider');
  return context;
}
