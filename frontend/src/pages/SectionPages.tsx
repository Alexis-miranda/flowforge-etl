import { useApp } from '../app/AppProvider';
import { pick } from '../app/i18n';
import { useAuth } from '../auth/AuthProvider';
import { FrontReceipts } from '../features/front/FrontReceipts';
import { SourceManagement } from '../features/sources/SourceManagement';
import { UserManagement } from '../features/users/UserManagement';
import { AdminOnly } from './PageStates';
import { Link } from 'react-router-dom';

export function UsersPage() {
  const { language } = useApp();
  const { isAdmin, username } = useAuth();
  return <AdminOnly isAdmin={isAdmin}><UserManagement currentUsername={username ?? ''} language={language}/></AdminOnly>;
}

export function SourcesPage() {
  const { language } = useApp();
  const { isAdmin } = useAuth();
  return <AdminOnly isAdmin={isAdmin}><SourceManagement language={language}/></AdminOnly>;
}

export function FrontPage() {
  const { language } = useApp();
  const { isAdmin } = useAuth();
  return <FrontReceipts language={language} canReceive={isAdmin}/>;
}

export function NotFoundPage() {
  const { language } = useApp();
  const words = pick(language, {
    en: { title: 'Page not found', back: 'Go to the overview' },
    es: { title: 'Página no encontrada', back: 'Ir al resumen' },
    fr: { title: 'Page introuvable', back: 'Aller à la vue d’ensemble' },
  });
  return <div className="empty"><h1>{words.title}</h1><Link to="/">{words.back}</Link></div>;
}
