import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { Database, History, LayoutDashboard, ListChecks, Moon, ReceiptText, Settings, ShieldCheck, Sun, Workflow } from 'lucide-react';
import type { ReactNode } from 'react';
import { useApp, type Language } from '../app/AppProvider';
import { pick } from '../app/i18n';
import { useAuth } from '../auth/AuthProvider';
import { systemApi } from '../api/endpoints';
import { useApiResource } from '../hooks/useApiResource';

type NavItem = { to: string; label: string; icon: ReactNode; group: 'operations' | 'administration'; adminOnly?: boolean; end?: boolean };

const copy = {
  en: { overview: 'Overview', pipelines: 'Pipelines', executions: 'Executions', history: 'History', sources: 'Sources', front: 'FRONT receipts', users: 'Users', settings: 'Settings', nav: 'Main navigation', connected: 'Connected', connecting: 'Connecting…', disconnected: 'Disconnected', dbDown: 'Database unavailable', signOut: 'Sign out', product: 'ETL operations', operations: 'Operations', administration: 'Administration', admin: 'Administrator', viewer: 'Read only' },
  es: { overview: 'Resumen', pipelines: 'Pipelines', executions: 'Ejecuciones', history: 'Historial', sources: 'Fuentes', front: 'Recepciones FRONT', users: 'Usuarios', settings: 'Ajustes', nav: 'Navegación principal', connected: 'Conectada', connecting: 'Conectando…', disconnected: 'Sin conexión', dbDown: 'Base de datos no disponible', signOut: 'Salir', product: 'Operaciones ETL', operations: 'Operaciones', administration: 'Administración', admin: 'Administrador', viewer: 'Solo lectura' },
  fr: { overview: 'Vue d’ensemble', pipelines: 'Pipelines', executions: 'Exécutions', history: 'Historique', sources: 'Sources', front: 'Réceptions FRONT', users: 'Utilisateurs', settings: 'Paramètres', nav: 'Navigation principale', connected: 'Connectée', connecting: 'Connexion…', disconnected: 'Déconnectée', dbDown: 'Base de données indisponible', signOut: 'Déconnexion', product: 'Opérations ETL', operations: 'Opérations', administration: 'Administration', admin: 'Administrateur', viewer: 'Lecture seule' },
};

export function AppLayout() {
  const { t, language, setLanguage, theme, setTheme } = useApp();
  const { username, isAdmin, logout } = useAuth();
  const { pathname } = useLocation();
  const words = pick(language, copy);
  // One light call keeps the connection indicator honest on every page.
  const system = useApiResource('system-info', signal => systemApi.info({ signal }), { refreshMs: 15000 });

  const items: NavItem[] = [
    { to: '/', label: words.overview, icon: <LayoutDashboard size={16}/>, group: 'operations', end: true },
    { to: '/executions', label: words.executions, icon: <ListChecks size={16}/>, group: 'operations' },
    { to: '/history', label: words.history, icon: <History size={16}/>, group: 'operations' },
    { to: '/front', label: words.front, icon: <ReceiptText size={16}/>, group: 'operations' },
    { to: '/pipelines', label: words.pipelines, icon: <Workflow size={16}/>, group: 'administration' },
    { to: '/sources', label: words.sources, icon: <Database size={16}/>, group: 'administration', adminOnly: true },
    { to: '/users', label: words.users, icon: <ShieldCheck size={16}/>, group: 'administration', adminOnly: true },
    { to: '/settings', label: words.settings, icon: <Settings size={16}/>, group: 'administration' },
  ];
  const visible = items.filter(item => !item.adminOnly || isAdmin);
  const current = [...visible].reverse().find(item => item.end ? pathname === item.to : pathname.startsWith(item.to));
  const connection = system.data
    ? (system.data.database.available ? words.connected : words.dbDown)
    : system.error ? words.disconnected : words.connecting;

  const navGroup = (group: NavItem['group']) => visible.filter(item => item.group === group)
    .map(item => <NavLink key={item.to} to={item.to} end={item.end}
      className={({ isActive }) => isActive ? 'active' : ''}>{item.icon}{item.label}</NavLink>);

  return <div className="shell">
    <aside className="sidebar">
      <div className="brand">
        <div className="brand-mark" aria-hidden="true">FF</div>
        <div className="brand-text"><b>FlowForge</b><small>{words.product}</small></div>
      </div>
      <nav className="admin-nav" aria-label={words.nav}>
        <div className="nav-label">{words.operations}</div>
        {navGroup('operations')}
        <div className="nav-label nav-label-spaced">{words.administration}</div>
        {navGroup('administration')}
      </nav>
      <div className="sidebar-bottom">
        <div className="connection" role="status">
          <span className={`online-dot ${system.data?.database.available ? '' : 'offline'}`}/>
          <div><b>FlowForge API</b><small>{connection}{system.data?.version ? ` · v${system.data.version}` : ''}</small></div>
        </div>
      </div>
    </aside>
    <main className="main">
      <header className="topbar">
        <div className="crumb">FlowForge ETL <span>/</span> <b>{current?.label ?? ''}</b></div>
        <div className="top-actions">
          <label className="language-control"><span className="sr-only">{t('language')}</span>
            <select value={language} onChange={event => setLanguage(event.target.value as Language)} aria-label={t('language')}>
              <option value="en">EN</option><option value="es">ES</option><option value="fr">FR</option>
            </select>
          </label>
          <button className="icon-btn theme-toggle" onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}
            aria-label={theme === 'dark' ? t('themeDark') : t('themeLight')}>
            {theme === 'dark' ? <Sun size={16}/> : <Moon size={16}/>}
          </button>
          <span className="top-divider" aria-hidden="true"/>
          <div className="user-chip">
            <span className="user-avatar" aria-hidden="true">{(username ?? '').slice(0, 2)}</span>
            <span className="user-chip-text">
              <span className="auth-user">{username}</span>
              <span className="user-role">{isAdmin ? words.admin : words.viewer}</span>
            </span>
          </div>
          <button className="text-btn" onClick={logout}>{words.signOut}</button>
        </div>
      </header>
      <div className="page"><Outlet/></div>
    </main>
  </div>;
}
