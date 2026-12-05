import { useState, type FormEvent, type ReactNode } from 'react';
import { DEMO_CREDENTIALS, DEMO_MODE } from '../demo/demoMode';
import { useAuth } from './AuthProvider';

export function AuthGate({ children }: { children: ReactNode }) {
  const { username } = useAuth();
  if (!username) return <LoginScreen />;
  return <>{children}</>;
}

function LoginScreen() {
  const { login } = useAuth();
  const [username, setUsername] = useState(DEMO_MODE ? DEMO_CREDENTIALS.username : '');
  const [password, setPassword] = useState(DEMO_MODE ? DEMO_CREDENTIALS.password : '');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setError('');
    setBusy(true);
    try {
      await login(username, password);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'No se pudo iniciar sesión.');
    } finally {
      setBusy(false);
    }
  };

  return <main className="auth-screen">
    <form className="auth-card" onSubmit={submit}>
      <div className="auth-brand"><div className="brand-mark" aria-hidden="true">FF</div>FlowForge<span>Operaciones ETL</span></div>
      <h1>Iniciar sesión</h1>
      <p>Introduce tus credenciales para acceder a FlowForge.</p>
      {DEMO_MODE && <p className="demo-login-hint">
        Demo pública con datos simulados: entra con <b>{DEMO_CREDENTIALS.username}</b> / <b>{DEMO_CREDENTIALS.password}</b> (o cualquier usuario y contraseña).
      </p>}
      <label>Usuario<input autoComplete="username" value={username}
        onChange={event => setUsername(event.target.value)} required /></label>
      <label>Contraseña<input type="password" autoComplete="current-password" value={password}
        onChange={event => setPassword(event.target.value)} required /></label>
      {error && <div className="auth-error" role="alert">{error}</div>}
      <button type="submit" disabled={busy}>{busy ? 'Conectando…' : 'Entrar'}</button>
    </form>
  </main>;
}
