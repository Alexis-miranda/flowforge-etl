import { createContext, useContext, useMemo, useState, type ReactNode } from 'react';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

type AuthContextValue = {
  authorization: string | null;
  username: string | null;
  roles: string[];
  login: (username: string, password: string) => Promise<void>;
  logout: () => void;
};

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [authorization, setAuthorization] = useState<string | null>(null);
  const [username, setUsername] = useState<string | null>(null);
  const [roles, setRoles] = useState<string[]>([]);

  const logout = () => {
    setAuthorization(null);
    setUsername(null);
    setRoles([]);
  };

  const login = async (user: string, password: string) => {
    const bytes = new TextEncoder().encode(`${user}:${password}`);
    const binary = Array.from(bytes, byte => String.fromCharCode(byte)).join('');
    const header = `Basic ${btoa(binary)}`;
    const response = await fetch(`${API_BASE}/api/auth/me`, {
      headers: { Authorization: header },
      cache: 'no-store',
    });
    if (!response.ok) {
      throw new Error(response.status === 401
        ? 'Usuario o contraseña incorrectos.'
        : `No se pudo iniciar sesión (HTTP ${response.status}).`);
    }
    const profile = await response.json() as { username: string; roles: string[] };
    setAuthorization(header);
    setUsername(profile.username);
    setRoles(profile.roles);
  };

  const value = useMemo(() => ({ authorization, username, roles, login, logout }),
    [authorization, username, roles]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth must be used within AuthProvider');
  return context;
}
