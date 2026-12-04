import type { ReactNode } from 'react';
import { useApp } from '../app/AppProvider';
import { pick } from '../app/i18n';
import { ApiError } from '../api/client';

const copy = {
  en: { loading: 'Loading…', unreachable: 'Could not reach the API. Check that it is running.', retry: 'Retry', notFound: 'Not found.', forbidden: 'This section is only available to administrators.' },
  es: { loading: 'Cargando…', unreachable: 'No se pudo conectar con la API. Comprueba que esté arrancada.', retry: 'Reintentar', notFound: 'No encontrado.', forbidden: 'Esta sección solo está disponible para administradores.' },
  fr: { loading: 'Chargement…', unreachable: 'Impossible de joindre l’API. Vérifiez qu’elle est démarrée.', retry: 'Réessayer', notFound: 'Introuvable.', forbidden: 'Cette section est réservée aux administrateurs.' },
};

export function Loading() {
  const { language } = useApp();
  return <div className="empty" role="status">{pick(language, copy).loading}</div>;
}

/** Shows the API's own message when it sent one, otherwise a connection hint. */
export function LoadError({ error, onRetry }: { error: Error; onRetry?: () => void }) {
  const { language } = useApp();
  const words = pick(language, copy);
  const message = error instanceof ApiError
    ? (error.status === 404 ? words.notFound : error.message)
    : words.unreachable;
  return <div className="user-feedback error" role="alert">
    {message}{onRetry && <> <button className="text-btn" onClick={onRetry}>{words.retry}</button></>}
  </div>;
}

export function AdminOnly({ isAdmin, children }: { isAdmin: boolean; children: ReactNode }) {
  const { language } = useApp();
  if (!isAdmin) return <div className="user-feedback error" role="alert">{pick(language, copy).forbidden}</div>;
  return <>{children}</>;
}

export function PageHeader({ eyebrow, title, intro, actions }: {
  eyebrow: string; title: string; intro?: string; actions?: ReactNode;
}) {
  return <div className="welcome">
    <div><div className="eyebrow">{eyebrow}</div><h1>{title}</h1>{intro && <p>{intro}</p>}</div>
    {actions && <div className="page-actions">{actions}</div>}
  </div>;
}
