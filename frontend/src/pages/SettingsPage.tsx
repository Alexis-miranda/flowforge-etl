import { useState, type FormEvent } from 'react';
import { useApp, type Language, type Theme } from '../app/AppProvider';
import { formatDateTime, pick } from '../app/i18n';
import { useAuth } from '../auth/AuthProvider';
import { basicAuthorization, setCredentials } from '../api/client';
import { systemApi, usersApi } from '../api/endpoints';
import { useApiResource } from '../hooks/useApiResource';
import { LoadError, PageHeader } from './PageStates';

const MIN_PASSWORD = 12;

const copy = {
  en: { eyebrow: 'SETTINGS', title: 'Settings', intro: 'System information is read-only. Preferences are kept in this browser.', system: 'System', version: 'Version', built: 'Built', database: 'Database', available: 'available', unavailable: 'unavailable', pending: 'Requests waiting', running: 'Running executions', maxUpload: 'Maximum upload', backOffice: 'Default back-office code', preferences: 'Preferences', theme: 'Theme', dark: 'Dark', light: 'Light', language: 'Language', password: 'Change my password', newPassword: 'New password', confirm: 'Repeat the new password', save: 'Change password', saving: 'Saving…', tooShort: `At least ${MIN_PASSWORD} characters.`, mismatch: 'The passwords do not match.', changed: 'Password changed.' },
  es: { eyebrow: 'AJUSTES', title: 'Ajustes', intro: 'La información del sistema es de solo lectura. Las preferencias se guardan en este navegador.', system: 'Sistema', version: 'Versión', built: 'Compilada', database: 'Base de datos', available: 'disponible', unavailable: 'no disponible', pending: 'Solicitudes en espera', running: 'Ejecuciones en curso', maxUpload: 'Subida máxima', backOffice: 'Código de back office por defecto', preferences: 'Preferencias', theme: 'Tema', dark: 'Oscuro', light: 'Claro', language: 'Idioma', password: 'Cambiar mi contraseña', newPassword: 'Nueva contraseña', confirm: 'Repite la nueva contraseña', save: 'Cambiar contraseña', saving: 'Guardando…', tooShort: `Al menos ${MIN_PASSWORD} caracteres.`, mismatch: 'Las contraseñas no coinciden.', changed: 'Contraseña cambiada.' },
  fr: { eyebrow: 'PARAMÈTRES', title: 'Paramètres', intro: 'Les informations système sont en lecture seule. Les préférences sont gardées dans ce navigateur.', system: 'Système', version: 'Version', built: 'Compilée', database: 'Base de données', available: 'disponible', unavailable: 'indisponible', pending: 'Demandes en attente', running: 'Exécutions en cours', maxUpload: 'Téléversement maximum', backOffice: 'Code back-office par défaut', preferences: 'Préférences', theme: 'Thème', dark: 'Sombre', light: 'Clair', language: 'Langue', password: 'Changer mon mot de passe', newPassword: 'Nouveau mot de passe', confirm: 'Répétez le nouveau mot de passe', save: 'Changer le mot de passe', saving: 'Enregistrement…', tooShort: `Au moins ${MIN_PASSWORD} caractères.`, mismatch: 'Les mots de passe ne correspondent pas.', changed: 'Mot de passe changé.' },
};

export function SettingsPage() {
  const { language, setLanguage, theme, setTheme } = useApp();
  const { username } = useAuth();
  const words = pick(language, copy);
  const system = useApiResource('settings-system', signal => systemApi.info({ signal }));
  const info = system.data;

  const [password, setPassword] = useState('');
  const [confirm, setConfirm] = useState('');
  const [busy, setBusy] = useState(false);
  const [feedback, setFeedback] = useState<{ kind: 'error' | 'success'; text: string } | null>(null);

  const changePassword = async (event: FormEvent) => {
    event.preventDefault();
    if (password.length < MIN_PASSWORD) { setFeedback({ kind: 'error', text: words.tooShort }); return; }
    if (password !== confirm) { setFeedback({ kind: 'error', text: words.mismatch }); return; }
    setBusy(true);
    setFeedback(null);
    try {
      await usersApi.changePassword(username ?? '', password);
      // The old Basic credentials stop working now; keep the session alive with the new ones.
      setCredentials(basicAuthorization(username ?? '', password));
      setPassword('');
      setConfirm('');
      setFeedback({ kind: 'success', text: words.changed });
    } catch (failure) {
      setFeedback({ kind: 'error', text: failure instanceof Error ? failure.message : String(failure) });
    } finally {
      setBusy(false);
    }
  };

  return <>
    <PageHeader eyebrow={words.eyebrow} title={words.title} intro={words.intro}/>
    <div className="users-grid">
      <section className="panel user-list-panel">
        <div className="panel-head"><div><h2>{words.system}</h2></div></div>
        {system.error && !info ? <LoadError error={system.error} onRetry={system.reload}/> :
          <dl className="info-list">
            <dt>{words.version}</dt><dd>{info?.version ?? '—'}</dd>
            <dt>{words.built}</dt><dd>{formatDateTime(info?.builtAt, language)}</dd>
            <dt>{words.database}</dt><dd>{info ? `${info.database.product ?? ''} ${info.database.version ?? ''} · ${info.database.available ? words.available : words.unavailable}` : '—'}</dd>
            <dt>{words.pending}</dt><dd>{info?.backlog?.pendingRequests ?? '—'}</dd>
            <dt>{words.running}</dt><dd>{info?.backlog?.runningExecutions ?? '—'}</dd>
            <dt>{words.maxUpload}</dt><dd>{info ? `${Math.round(info.uploads.maxBytes / 1024 / 1024)} MiB` : '—'}</dd>
            <dt>{words.backOffice}</dt><dd>{info?.uploads.defaultBackOfficeCode ?? '—'}</dd>
          </dl>}
      </section>
      <div className="settings-column">
        <section className="panel user-create-panel">
          <div className="panel-head"><div><h2>{words.preferences}</h2></div></div>
          <label htmlFor="settings-theme">{words.theme}</label>
          <select id="settings-theme" className="form-input" value={theme} onChange={event => setTheme(event.target.value as Theme)}>
            <option value="dark">{words.dark}</option><option value="light">{words.light}</option>
          </select>
          <label htmlFor="settings-language">{words.language}</label>
          <select id="settings-language" className="form-input" value={language} onChange={event => setLanguage(event.target.value as Language)}>
            <option value="en">English</option><option value="es">Español</option><option value="fr">Français</option>
          </select>
        </section>
        <form className="panel user-create-panel" onSubmit={changePassword}>
          <div className="panel-head"><div><h2>{words.password}</h2><p>{username}</p></div></div>
          <label htmlFor="settings-password">{words.newPassword}</label>
          <input id="settings-password" className="form-input" type="password" autoComplete="new-password" value={password} onChange={event => setPassword(event.target.value)} disabled={busy}/>
          <label htmlFor="settings-confirm">{words.confirm}</label>
          <input id="settings-confirm" className="form-input" type="password" autoComplete="new-password" value={confirm} onChange={event => setConfirm(event.target.value)} disabled={busy}/>
          {feedback && <div className={`user-feedback ${feedback.kind}`} role={feedback.kind === 'error' ? 'alert' : 'status'}>{feedback.text}</div>}
          <div className="modal-actions"><button className="primary" type="submit" disabled={busy}>{busy ? words.saving : words.save}</button></div>
        </form>
      </div>
    </div>
  </>;
}
