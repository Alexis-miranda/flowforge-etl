import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Database, Plus, RefreshCw, ToggleLeft, ToggleRight } from 'lucide-react';
import type { Language } from '../../app/AppProvider';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

type Source = {
  sourceCode: string;
  displayName: string;
  countryCode: string;
  functionalArea: string;
  formatCode: string;
  fileExtension: string;
  delimiter: string;
  hasHeader: boolean;
  enabled: boolean;
  createdAt?: string;
};

type Props = {
  authorization: string;
  language: Language;
  onChanged: () => void;
};

const copy = {
  es: {
    eyebrow: 'CONFIGURACIÓN', title: 'Fuentes Back Office',
    intro: 'Registra los orígenes simulados que pueden enviar archivos CASH.',
    add: 'Registrar fuente', code: 'Código de fuente', name: 'Nombre visible',
    country: 'País (ISO)', format: 'Formato', delimiter: 'Delimitador',
    header: 'El CSV incluye cabecera', create: 'Registrar', creating: 'Registrando…',
    registered: 'Fuentes registradas', source: 'Fuente', config: 'Configuración',
    status: 'Estado', actions: 'Acciones', enabled: 'Activa', disabled: 'Desactivada',
    enable: 'Activar', disable: 'Desactivar', refresh: 'Actualizar',
    empty: 'No hay fuentes registradas.', loading: 'Cargando fuentes…',
    error: 'No se pudo completar la operación.', required: 'Completa todos los campos.',
    help: 'El código se utiliza como identificador del Back Office para nombrar las salidas CASH.',
    csv: 'CSV separado por coma', noHeader: 'Sin cabecera: se usa el orden accountCode, adjustmentId, currency, amount.',
  },
  en: {
    eyebrow: 'CONFIGURATION', title: 'Back Office sources',
    intro: 'Register simulated sources that can submit CASH files.',
    add: 'Register source', code: 'Source code', name: 'Display name',
    country: 'Country (ISO)', format: 'Format', delimiter: 'Delimiter',
    header: 'CSV includes a header row', create: 'Register', creating: 'Registering…',
    registered: 'Registered sources', source: 'Source', config: 'Configuration',
    status: 'Status', actions: 'Actions', enabled: 'Enabled', disabled: 'Disabled',
    enable: 'Enable', disable: 'Disable', refresh: 'Refresh',
    empty: 'No sources registered.', loading: 'Loading sources…',
    error: 'The operation could not be completed.', required: 'Complete all fields.',
    help: 'The code is also used as the Back Office identifier in CASH output filenames.',
    csv: 'Comma-separated CSV', noHeader: 'Without header: columns use accountCode, adjustmentId, currency, amount order.',
  },
  fr: {
    eyebrow: 'CONFIGURATION', title: 'Sources Back Office',
    intro: 'Enregistrez les sources simulées autorisées à envoyer des fichiers CASH.',
    add: 'Enregistrer une source', code: 'Code source', name: 'Nom affiché',
    country: 'Pays (ISO)', format: 'Format', delimiter: 'Séparateur',
    header: 'Le CSV contient une ligne d’en-tête', create: 'Enregistrer', creating: 'Enregistrement…',
    registered: 'Sources enregistrées', source: 'Source', config: 'Configuration',
    status: 'État', actions: 'Actions', enabled: 'Active', disabled: 'Désactivée',
    enable: 'Activer', disable: 'Désactiver', refresh: 'Actualiser',
    empty: 'Aucune source enregistrée.', loading: 'Chargement des sources…',
    error: 'Impossible de terminer l’opération.', required: 'Remplissez tous les champs.',
    help: 'Le code sert aussi d’identifiant Back Office pour nommer les fichiers CASH de sortie.',
    csv: 'CSV séparé par virgule', noHeader: 'Sans en-tête : ordre accountCode, adjustmentId, currency, amount.',
  },
} as const;

async function errorMessage(response: Response, fallback: string) {
  try {
    const body = await response.json() as { detail?: string; message?: string; error?: string };
    return body.detail || body.message || body.error || fallback;
  } catch {
    return fallback;
  }
}

export function SourceManagement({ authorization, language, onChanged }: Props) {
  const t = copy[language];
  const [sources, setSources] = useState<Source[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [sourceCode, setSourceCode] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [countryCode, setCountryCode] = useState('');
  const [formatCode, setFormatCode] = useState('CASH_CSV_V1');
  const [delimiter, setDelimiter] = useState(',');
  const [hasHeader, setHasHeader] = useState(true);

  const loadSources = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const response = await fetch(`${API_BASE}/api/sources`, {
        headers: { Authorization: authorization }, cache: 'no-store',
      });
      if (!response.ok) throw new Error(await errorMessage(response, t.error));
      setSources(await response.json() as Source[]);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.error);
    } finally {
      setLoading(false);
    }
  }, [authorization, t.error]);

  useEffect(() => { void loadSources(); }, [loadSources]);

  const createSource = async (event: FormEvent) => {
    event.preventDefault();
    setError('');
    setNotice('');
    if (!sourceCode.trim() || !displayName.trim() || !countryCode.trim() || !formatCode.trim()) {
      setError(t.required);
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(`${API_BASE}/api/sources`, {
        method: 'POST',
        headers: { Authorization: authorization, 'Content-Type': 'application/json' },
        body: JSON.stringify({
          sourceCode: sourceCode.trim().toUpperCase(),
          displayName: displayName.trim(),
          countryCode: countryCode.trim().toUpperCase(),
          functionalArea: 'CASH',
          formatCode: formatCode.trim().toUpperCase(),
          fileExtension: '.csv',
          delimiter,
          hasHeader,
        }),
      });
      if (!response.ok) throw new Error(await errorMessage(response, t.error));
      setNotice(`${sourceCode.trim().toUpperCase()} · ${displayName.trim()}`);
      setSourceCode('');
      setDisplayName('');
      setCountryCode('');
      await loadSources();
      onChanged();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.error);
    } finally {
      setBusy(false);
    }
  };

  const toggleSource = async (source: Source) => {
    setError('');
    setNotice('');
    setBusy(true);
    try {
      const response = await fetch(`${API_BASE}/api/sources/${encodeURIComponent(source.sourceCode)}/enabled`, {
        method: 'PATCH',
        headers: { Authorization: authorization, 'Content-Type': 'application/json' },
        body: JSON.stringify({ enabled: !source.enabled }),
      });
      if (!response.ok) throw new Error(await errorMessage(response, t.error));
      await loadSources();
      onChanged();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.error);
    } finally {
      setBusy(false);
    }
  };

  return <section className="users-page">
    <div className="welcome">
      <div><div className="eyebrow">{t.eyebrow}</div><h1>{t.title}</h1><p>{t.intro}</p></div>
      <button className="secondary users-refresh" onClick={() => void loadSources()} disabled={loading || busy}><RefreshCw size={14}/>{t.refresh}</button>
    </div>
    <div className="users-grid">
      <form className="panel user-create-panel" onSubmit={createSource}>
        <div className="panel-head"><div><h2><Plus size={16}/>{t.add}</h2><p>{t.help}</p></div></div>
        <label htmlFor="source-code">{t.code}</label>
        <input id="source-code" className="form-input" value={sourceCode} onChange={event => setSourceCode(event.target.value.toUpperCase())} minLength={2} maxLength={30} pattern="[A-Z0-9_-]+" required disabled={busy}/>
        <label htmlFor="source-name">{t.name}</label>
        <input id="source-name" className="form-input" value={displayName} onChange={event => setDisplayName(event.target.value)} maxLength={120} required disabled={busy}/>
        <label htmlFor="source-country">{t.country}</label>
        <input id="source-country" className="form-input" value={countryCode} onChange={event => setCountryCode(event.target.value.toUpperCase())} minLength={2} maxLength={2} pattern="[A-Z]{2}" placeholder="GB" required disabled={busy}/>
        <label htmlFor="source-format">{t.format}</label>
        <input id="source-format" className="form-input" value={formatCode} onChange={event => setFormatCode(event.target.value.toUpperCase())} maxLength={40} required disabled={busy}/>
        <label htmlFor="source-delimiter">{t.delimiter}</label>
        <select id="source-delimiter" className="form-input" value={delimiter} onChange={event => setDelimiter(event.target.value)} disabled={busy}>
          <option value=",">,</option><option value=";">;</option><option value="|">|</option><option value="\t">Tab</option>
        </select>
        <label className="source-checkbox"><input type="checkbox" checked={hasHeader} onChange={event => setHasHeader(event.target.checked)} disabled={busy}/>{t.header}</label>
        {!hasHeader && <small className="user-field-help">{t.noHeader}</small>}
        <div className="modal-actions"><button className="primary" type="submit" disabled={busy}><Database size={14}/>{busy ? t.creating : t.create}</button></div>
      </form>
      <section className="panel user-list-panel">
        <div className="panel-head"><div><h2><Database size={16}/>{t.registered}</h2><p>{sources.length} · CASH</p></div></div>
        {error && <div className="user-feedback error" role="alert">{error}</div>}
        {notice && <div className="user-feedback success" role="status">{notice}</div>}
        {loading ? <div className="empty">{t.loading}</div> : sources.length === 0 ? <div className="empty">{t.empty}</div> :
          <div className="user-table-wrap"><table className="user-table source-table"><thead><tr><th>{t.source}</th><th>{t.config}</th><th>{t.status}</th><th>{t.actions}</th></tr></thead>
            <tbody>{sources.map(source => <tr key={source.sourceCode}>
              <td><span className="managed-user-name"><Database size={14}/><span>{source.displayName}<small>{source.sourceCode} · {source.countryCode}</small></span></span></td>
              <td><span className="role-pill">CSV {source.delimiter === '\t' ? 'TAB' : source.delimiter}</span><small className="source-header-state">{source.hasHeader ? 'HEADER' : 'NO HEADER'}</small></td>
              <td><span className={`user-state ${source.enabled ? 'enabled' : 'disabled'}`}>{source.enabled ? t.enabled : t.disabled}</span></td>
              <td><button className="user-toggle" disabled={busy} onClick={() => void toggleSource(source)}>{source.enabled ? <ToggleLeft size={14}/> : <ToggleRight size={14}/>}{source.enabled ? t.disable : t.enable}</button></td>
            </tr>)}</tbody></table></div>}
      </section>
    </div>
  </section>;
}
