import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { Database, History, LayoutDashboard, ListChecks, Moon, ReceiptText, Settings, ShieldCheck, Sun, Workflow } from 'lucide-react';
import type { ReactNode } from 'react';
import { useApp, type Language } from '../app/AppProvider';
import { pick } from '../app/i18n';
import { useAuth } from '../auth/AuthProvider';
import { systemApi } from '../api/endpoints';
import { useApiResource } from '../hooks/useApiResource';

type NavItem = { to: string; label: string; icon: ReactNode; adminOnly?: boolean; end?: boolean };

const copy = {
  en: { overview: 'Overview', pipelines: 'Pipelines', executions: 'Executions', history: 'History', sources: 'Sources', front: 'FRONT receipts', users: 'Users', settings: 'Settings', nav: 'Main navigation', connected: 'Connected', connecting: 'Connecting…', disconnected: 'Disconnected', dbDown: 'Database unavailable', signOut: 'Sign out' },
  es: { overview: 'Resumen', pipelines: 'Pipelines', executions: 'Ejecuciones', history: 'Historial', sources: 'Fuentes', front: 'Recepciones FRONT', users: 'Usuarios', settings: 'Ajustes', nav: 'Navegación principal', connected: 'Conectada', connecting: 'Conectando…', disconnected: 'Sin conexión', dbDown: 'Base de datos no disponible', signOut: 'Salir' },
  fr: { overview: 'Vue d’ensemble', pipelines: 'Pipelines', executions: 'Exécutions', history: 'Historique', sources: 'Sources', front: 'Réceptions FRONT', users: 'Utilisateurs', settings: 'Paramètres', nav: 'Navigation principale', connected: 'Connectée', connecting: 'Connexion…', disconnected: 'Déconnectée', dbDown: 'Base de données indisponible', signOut: 'Déconnexion' },
};

export function AppLayout() {
  const { t, language, setLanguage, theme, setTheme } = useApp();
  const { username, isAdmin, logout } = useAuth();
  const { pathname } = useLocation();
  const words = pick(language, copy);
  // One light call keeps the connection indicator honest on every page.
  const system = useApiResource('system-info', signal => systemApi.info({ signal }), { refreshMs: 15000 });

  const items: NavItem[] = [
    { to: '/', label: words.overview, icon: <LayoutDashboard size={15}/>, end: true },
    { to: '/pipelines', label: words.pipelines, icon: <Workflow size={15}/> },
    { to: '/executions', label: words.executions, icon: <ListChecks size={15}/> },
    { to: '/history', label: words.history, icon: <History size={15}/> },
    { to: '/sources', label: words.sources, icon: <Database size={15}/>, adminOnly: true },
    { to: '/front', label: words.front, icon: <ReceiptText size={15}/> },
    { to: '/users', label: words.users, icon: <ShieldCheck size={15}/>, adminOnly: true },
    { to: '/settings', label: words.settings, icon: <Settings size={15}/> },
  ];
  const visible = items.filter(item => !item.adminOnly || isAdmin);
  const current = [...visible].reverse().find(item => item.end ? pathname === item.to : pathname.startsWith(item.to));
  const connection = system.data
    ? (system.data.database.available ? words.connected : words.dbDown)
    : system.error ? words.disconnected : words.connecting;

  return <div className="shell">
    <aside className="sidebar">
      <div className="brand"><div className="brand-mark"><Workflow size={19}/></div><span>flowforge</span><small>ETL</small></div>
      <nav className="admin-nav" aria-label={words.nav}>
        {visible.map(item => <NavLink key={item.to} to={item.to} end={item.end}
          className={({ isActive }) => isActive ? 'active' : ''}>{item.icon}{item.label}</NavLink>)}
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
          <span className="auth-user">{username}</span>
          <button className="text-btn" onClick={logout}>{words.signOut}</button>
          <button className="icon-btn theme-toggle" onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}
            aria-label={theme === 'dark' ? t('themeDark') : t('themeLight')}>
            {theme === 'dark' ? <Sun size={17}/> : <Moon size={17}/>}
          </button>
        </div>
      </header>
      <div className="page"><Outlet/></div>
    </main>
  </div>;
}
