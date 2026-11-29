import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { RefreshCw, ShieldCheck, UserPlus, UserRound, UserX } from 'lucide-react';
import type { Language } from '../../app/AppProvider';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

type ManagedUser = {
  username: string;
  role: 'ADMIN' | 'VIEWER';
  enabled: boolean;
  createdAt: string;
};

type Props = {
  authorization: string;
  currentUsername: string;
  language: Language;
};

const copy = {
  es: {
    eyebrow: 'ADMINISTRACIÓN', title: 'Gestión de usuarios',
    intro: 'Crea cuentas y controla quién puede operar o consultar FlowForge.',
    create: 'Crear usuario', username: 'Nombre de usuario', password: 'Contraseña',
    role: 'Rol', admin: 'Administrador', viewer: 'Solo lectura (Viewer)',
    submit: 'Crear cuenta', creating: 'Creando…', users: 'Usuarios registrados',
    account: 'Usuario', created: 'Creado', state: 'Estado', actions: 'Acciones',
    active: 'Activo', disabled: 'Desactivado', disable: 'Desactivar', enable: 'Activar',
    loading: 'Cargando usuarios…', empty: 'Todavía no hay usuarios.',
    minPassword: 'La contraseña debe tener al menos 12 caracteres.',
    usernameRule: 'Usa entre 3 y 100 caracteres: letras, números, punto, guion o guion bajo.',
    self: 'No puedes desactivar tu propia cuenta.',
    lastAdmin: 'No se puede desactivar el último administrador activo.',
    genericError: 'No se pudo completar la operación.', refresh: 'Actualizar',
    protected: 'Esta sección solo está disponible para administradores.',
    roleHelp: 'ADMIN puede gestionar y ejecutar procesos. VIEWER solo puede consultar datos.',
  },
  en: {
    eyebrow: 'ADMINISTRATION', title: 'User management',
    intro: 'Create accounts and control who can operate or view FlowForge.',
    create: 'Create user', username: 'Username', password: 'Password',
    role: 'Role', admin: 'Administrator', viewer: 'Read only (Viewer)',
    submit: 'Create account', creating: 'Creating…', users: 'Registered users',
    account: 'User', created: 'Created', state: 'Status', actions: 'Actions',
    active: 'Active', disabled: 'Disabled', disable: 'Disable', enable: 'Enable',
    loading: 'Loading users…', empty: 'No users yet.',
    minPassword: 'Password must contain at least 12 characters.',
    usernameRule: 'Use 3-100 characters: letters, numbers, dot, hyphen or underscore.',
    self: 'You cannot disable your own account.',
    lastAdmin: 'The last enabled administrator cannot be disabled.',
    genericError: 'The operation could not be completed.', refresh: 'Refresh',
    protected: 'This section is only available to administrators.',
    roleHelp: 'ADMIN can manage and run processes. VIEWER can only read data.',
  },
  fr: {
    eyebrow: 'ADMINISTRATION', title: 'Gestion des utilisateurs',
    intro: 'Créez des comptes et contrôlez qui peut utiliser ou consulter FlowForge.',
    create: 'Créer un utilisateur', username: "Nom d’utilisateur", password: 'Mot de passe',
    role: 'Rôle', admin: 'Administrateur', viewer: 'Lecture seule (Viewer)',
    submit: 'Créer le compte', creating: 'Création…', users: 'Utilisateurs enregistrés',
    account: 'Utilisateur', created: 'Créé', state: 'État', actions: 'Actions',
    active: 'Actif', disabled: 'Désactivé', disable: 'Désactiver', enable: 'Activer',
    loading: 'Chargement des utilisateurs…', empty: 'Aucun utilisateur.',
    minPassword: 'Le mot de passe doit contenir au moins 12 caractères.',
    usernameRule: 'Utilisez 3 à 100 caractères : lettres, chiffres, point, tiret ou souligné.',
    self: 'Vous ne pouvez pas désactiver votre propre compte.',
    lastAdmin: 'Le dernier administrateur actif ne peut pas être désactivé.',
    genericError: "L’opération n’a pas pu être effectuée.", refresh: 'Actualiser',
    protected: 'Cette section est réservée aux administrateurs.',
    roleHelp: 'ADMIN peut gérer et lancer des processus. VIEWER peut uniquement consulter les données.',
  },
} as const;

async function responseError(response: Response, fallback: string): Promise<string> {
  try {
    const body = await response.json() as { detail?: string; message?: string; error?: string };
    return body.detail || body.message || body.error || fallback;
  } catch {
    return fallback;
  }
}

export function UserManagement({ authorization, currentUsername, language }: Props) {
  const t = copy[language];
  const [users, setUsers] = useState<ManagedUser[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [role, setRole] = useState<'ADMIN' | 'VIEWER'>('VIEWER');

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const response = await fetch(`${API_BASE}/api/users`, {
        headers: { Authorization: authorization }, cache: 'no-store',
      });
      if (!response.ok) throw new Error(await responseError(response, t.genericError));
      setUsers(await response.json() as ManagedUser[]);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.genericError);
    } finally {
      setLoading(false);
    }
  }, [authorization, t.genericError]);

  useEffect(() => { void loadUsers(); }, [loadUsers]);

  const createUser = async (event: FormEvent) => {
    event.preventDefault();
    setError('');
    setNotice('');
    if (password.length < 12) { setError(t.minPassword); return; }
    setBusy(true);
    try {
      const response = await fetch(' ${API_BASE}/api/users', {
        method: 'POST',
        headers: { Authorization: authorization, 'Content-Type': 'application/json' },
        body: JSON.stringify({ username: username.trim(), password, role }),
      });
      if (!response.ok) throw new Error(await responseError(response, t.genericError));
      setNotice(`${username.trim()} · ${role}`);
      setUsername('');
      setPassword('');
      setRole('VIEWER');
      await loadUsers();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.genericError);
    } finally {
      setBusy(false);
    }
  };

  const toggleUser = async (user: ManagedUser) => {
    setError('');
    setNotice('');
    if (user.username === currentUsername && user.enabled) { setError(t.self); return; }
    setBusy(true);
    try {
      const response = await fetch(`${API_BASE}/api/users/${encodeURIComponent(user.username)}/enabled`, {
        method: 'PATCH',
        headers: { Authorization: authorization, 'Content-Type': 'application/json' },
        body: JSON.stringify({ enabled: !user.enabled }),
      });
      if (!response.ok) throw new Error(await responseError(response, t.genericError));
      setNotice(`${user.username}: ${!user.enabled ? t.active : t.disabled}`);
      await loadUsers();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.genericError);
    } finally {
      setBusy(false);
    }
  };

  return <section className="users-page">
    <div className="welcome">
      <div><div className="eyebrow">{t.eyebrow}</div><h1>{t.title}</h1><p>{t.intro}</p></div>
      <button className="secondary users-refresh" onClick={() => void loadUsers()} disabled={loading || busy}><RefreshCw size={14}/>{t.refresh}</button>
    </div>
    <div className="users-grid">
      <form className="panel user-create-panel" onSubmit={createUser}>
        <div className="panel-head"><div><h2><UserPlus size={16}/>{t.create}</h2><p>{t.roleHelp}</p></div></div>
        <label htmlFor="managed-username">{t.username}</label>
        <input id="managed-username" className="form-input" value={username} onChange={event => setUsername(event.target.value)} minLength={3} maxLength={100} pattern="[A-Za-z0-9._-]+" title={t.usernameRule} required disabled={busy}/>
        <small className="user-field-help">{t.usernameRule}</small>
        <label htmlFor="managed-password">{t.password}</label>
        <input id="managed-password" className="form-input" type="password" autoComplete="new-password" value={password} onChange={event => setPassword(event.target.value)} minLength={12} required disabled={busy}/>
        <label htmlFor="managed-role">{t.role}</label>
        <select id="managed-role" className="form-input" value={role} onChange={event => setRole(event.target.value as 'ADMIN' | 'VIEWER')} disabled={busy}>
          <option value="VIEWER">{t.viewer}</option><option value="ADMIN">{t.admin}</option>
        </select>
        <div className="modal-actions"><button className="primary" type="submit" disabled={busy}><UserPlus size={14}/>{busy ? t.creating : t.submit}</button></div>
      </form>
      <section className="panel user-list-panel">
        <div className="panel-head"><div><h2><ShieldCheck size={16}/>{t.users}</h2><p>{users.length} · {t.account}</p></div></div>
        {error && <div className="user-feedback error" role="alert">{error}</div>}
        {notice && <div className="user-feedback success" role="status">{notice}</div>}
        {loading ? <div className="empty">{t.loading}</div> : users.length === 0 ? <div className="empty">{t.empty}</div> :
          <div className="user-table-wrap"><table className="user-table"><thead><tr><th>{t.account}</th><th>{t.role}</th><th>{t.state}</th><th>{t.created}</th><th>{t.actions}</th></tr></thead>
            <tbody>{users.map(user => <tr key={user.username}>
              <td><span className="managed-user-name"><UserRound size={14}/>{user.username}{user.username === currentUsername && <small>YOU</small>}</span></td>
              <td><span className={`role-pill role-${user.role.toLowerCase()}`}>{user.role}</span></td>
              <td><span className={`user-state ${user.enabled ? 'enabled' : 'disabled'}`}>{user.enabled ? t.active : t.disabled}</span></td>
              <td>{user.createdAt ? new Date(user.createdAt).toLocaleDateString() : '—'}</td>
              <td><button className="user-toggle" disabled={busy || (user.username === currentUsername && user.enabled)} onClick={() => void toggleUser(user)} title={user.username === currentUsername && user.enabled ? t.self : undefined}>{user.enabled ? <UserX size={13}/> : <UserRound size={13}/>}{user.enabled ? t.disable : t.enable}</button></td>
            </tr>)}</tbody></table></div>}
      </section>
    </div>
  </section>;
}
