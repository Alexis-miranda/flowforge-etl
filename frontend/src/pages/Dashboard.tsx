import { useEffect, useMemo, useState } from 'react';
import { Database, Moon, Plus, ReceiptText, ShieldCheck, Sun, Workflow } from 'lucide-react';
import { ExecutionsTable } from '../features/executions/ExecutionsTable';
import type { ExecutionFilter, Run, RunStatus } from '../features/executions/types';
import { ExecutionDetails } from '../features/executions/ExecutionDetails';
import { NewExecutionModal, type NewExecutionInput, type SourceOption } from '../features/executions/NewExecutionModal';
import { useApp } from '../app/AppProvider';
import { useAuth } from '../auth/AuthProvider';
import { UserManagement } from '../features/users/UserManagement';
import { SourceManagement } from '../features/sources/SourceManagement';
import { FrontReceipts } from '../features/front/FrontReceipts';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

function formatApiDate(value?: string | number | null): string {
  if (value === null || value === undefined || value === '') return '—';
  const numeric = typeof value === 'number' || /^\d+(\.\d+)?$/.test(String(value));
  const date = numeric ? new Date(Number(value) * 1000) : new Date(String(value));
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString();
}

function toRunStatus(status: string, startedAt?: string | null): RunStatus {
  const normalized = status.toUpperCase();
  if (normalized === 'PARTIAL_SUCCESS') return 'PartialSuccess';
  if (['SUCCEEDED', 'SUCCESS', 'COMPLETED'].includes(normalized)) return 'Succeeded';
  if (normalized === 'FAILED') return 'Failed';
  if (normalized === 'QUEUED' || normalized === 'PENDING') return 'Queued';
  if (normalized === 'DISPATCHED') return 'Dispatched';
  return startedAt ? 'Running' : 'Dispatched';
}

export default function Dashboard() {
  const { t, language, setLanguage, theme, setTheme } = useApp();
  const { authorization, username, roles, logout } = useAuth();
  const isAdmin = roles.includes('ADMIN');
  const [runs, setRuns] = useState<Run[]>([]);
  const [sources, setSources] = useState<SourceOption[]>([]);
  const [apiState, setApiState] = useState<'loading' | 'connected' | 'error'>('loading');
  const [filter, setFilter] = useState<ExecutionFilter>('All runs');
  const [query, setQuery] = useState('');
  const [modal, setModal] = useState(false);
  const [selected, setSelected] = useState<Run | null>(null);
  const [notice, setNotice] = useState('');
  const [activeSection, setActiveSection] = useState<'executions' | 'users' | 'sources' | 'front'>('executions');

  const filtered = useMemo(() => runs.filter(run =>
    (filter === 'All runs' || run.status === filter) &&
    [run.id, run.pipeline, run.status].join(' ').toLowerCase().includes(query.toLowerCase())
  ), [runs, filter, query]);

  const fileTotals = useMemo(() => ({
    processed: runs.filter(run => ['Succeeded', 'PartialSuccess', 'Failed'].includes(run.status)).length,
    succeeded: runs.filter(run => run.status === 'Succeeded').length,
    partial: runs.filter(run => run.status === 'PartialSuccess').length,
    failed: runs.filter(run => run.status === 'Failed').length
  }), [runs]);

  const refreshExecutions = async () => {
    if (!authorization) return;
    try {
      const response = await fetch(`${API_BASE}/api/executions?size=50`, {
        headers: { Authorization: authorization }, cache: 'no-store'
      });
      if (!response.ok) throw new Error(`API responded ${response.status}`);
      const payload = await response.json() as { items: Array<{
        executionId: string; pipelineId: string; status: string;
        requestedAt?: string | number | null; startedAt?: string | null;
        finishedAt?: string | null; errorMessage?: string | null;
        sourceFile?: string | null; failedStepId?: string | null;
        totalRecords?: number; validRecords?: number; rejectedRecords?: number;
      }> };
      const actualRuns: Run[] = payload.items.map(item => ({
        id: item.executionId,
        pipeline: item.pipelineId,
        requestedAt: formatApiDate(item.requestedAt),
        startedAt: item.startedAt ? formatApiDate(item.startedAt) : null,
        finishedAt: item.finishedAt ? formatApiDate(item.finishedAt) : null,
        status: toRunStatus(item.status, item.startedAt),
        errorMessage: item.errorMessage,
        sourceFile: item.sourceFile,
        failedStepId: item.failedStepId,
        totalRecords: item.totalRecords,
        validRecords: item.validRecords,
        rejectedRecords: item.rejectedRecords
      }));
      setRuns(actualRuns);
      setSelected(current => current ? actualRuns.find(run => run.id === current.id) ?? null : null);
      setApiState('connected');
    } catch {
      setApiState('error');
    }
  };

  useEffect(() => {
    if (!authorization) return;
    void refreshExecutions();
    void fetch(`${API_BASE}/api/sources`, {
      headers: { Authorization: authorization }, cache: 'no-store'
    }).then(async response => {
      if (!response.ok) throw new Error(`API responded ${response.status}`);
      const payload = await response.json() as SourceOption[];
      setSources(payload.filter(source => source.enabled));
    }).catch(() => setSources([]));
    const timer = window.setInterval(() => void refreshExecutions(), 5000);
    return () => window.clearInterval(timer);
  }, [authorization]);

  const launch = async ({ file, sourceCode }: NewExecutionInput) => {
    const response = await fetch(`${API_BASE}/api/uploads`, {
      method: 'POST',
      headers: { 'Content-Type': 'text/csv', 'X-File-Name': encodeURIComponent(file.name), 'X-Source-Code': sourceCode, Authorization: authorization ?? '' }, 
      body: file
    });
    const payload = await response.json();
    if (!response.ok) throw new Error(payload.error || (language === 'es' ? 'No se pudo subir el CSV.' : language === 'fr' ? 'Impossible de téléverser le fichier CSV.' : 'Could not upload the CSV file.'));
    setModal(false);
    setNotice(language === 'es'
      ? `CSV recibido. Ejecución ${payload.executionId} encolada.`
      : language === 'fr'
        ? `CSV reçu. Exécution ${payload.executionId} mise en file.`
        : `CSV received. Execution ${payload.executionId} queued.`);
    await refreshExecutions();
  };

  const toggleTheme = () => setTheme(theme === 'dark' ? 'light' : 'dark');

  return <div className="shell">
    <aside className="sidebar">
      <div className="brand"><div className="brand-mark"><Workflow size={19}/></div><span>flowforge</span><small>ETL</small></div>
      <nav className="admin-nav" aria-label="Navegación principal">
        <button className={activeSection === 'executions' ? 'active' : ''} onClick={() => setActiveSection('executions')}><Workflow size={15}/>Ejecuciones</button>
        {isAdmin && <button className={activeSection === 'sources' ? 'active' : ''} onClick={() => setActiveSection('sources')}><Database size={15}/>{language === 'es' ? 'Fuentes' : language === 'fr' ? 'Sources' : 'Sources'}</button>}
        <button className={activeSection === 'front' ? 'active' : ''} onClick={() => setActiveSection('front')}><ReceiptText size={15}/>{language === 'es' ? 'Recepciones FRONT' : language === 'fr' ? 'Réceptions FRONT' : 'FRONT receipts'}</button>
        {isAdmin && <button className={activeSection === 'users' ? 'active' : ''} onClick={() => setActiveSection('users')}><ShieldCheck size={15}/>Usuarios</button>}
      </nav>
      <div className="sidebar-bottom">
        <div className="connection"><span className="online-dot"/><div><b>FlowForge API</b><small>{apiState === 'connected' ? (language === 'es' ? 'Conectada' : language === 'fr' ? 'Connectée' : 'Connected') : apiState === 'loading' ? (language === 'es' ? 'Conectando…' : language === 'fr' ? 'Connexion…' : 'Connecting…') : (language === 'es' ? 'Sin conexión' : language === 'fr' ? 'Déconnectée' : 'Disconnected')}</small></div></div>
      </div>
    </aside>
    <main className="main">
      <header className="topbar">
        <div className="crumb">FlowForge ETL <span>/</span> <b>{activeSection === 'users' ? 'Usuarios' : activeSection === 'sources' ? (language === 'es' ? 'Fuentes' : language === 'fr' ? 'Sources' : 'Sources') : activeSection === 'front' ? (language === 'es' ? 'Recepciones FRONT' : language === 'fr' ? 'Réceptions FRONT' : 'FRONT receipts') : language === 'es' ? 'Ejecuciones' : language === 'fr' ? 'Exécutions' : 'Executions'}</b></div>
        <div className="top-actions">
          <label className="language-control"><span className="sr-only">{t('language')}</span>
            <select value={language} onChange={event => setLanguage(event.target.value as 'en' | 'es' | 'fr')} aria-label={t('language')}>
              <option value="en">EN</option><option value="es">ES</option><option value="fr">FR</option>
            </select>
          </label>
          <span className="auth-user">{username}</span>
          <button className="text-btn" onClick={logout}>Salir</button>
          <button className="icon-btn theme-toggle" onClick={toggleTheme} aria-label={theme === 'dark' ? t('themeDark') : t('themeLight')}>
            {theme === 'dark' ? <Sun size={17}/> : <Moon size={17}/>}
          </button>
        </div>
      </header>
      <div className="page">
        {activeSection === 'users' && isAdmin
          ? <UserManagement authorization={authorization ?? ''} currentUsername={username ?? ''} language={language}/>
          : activeSection === 'sources' && isAdmin
            ? <SourceManagement authorization={authorization ?? ''} language={language} onChanged={() => {
                void fetch(`${API_BASE}/api/sources`, { headers: { Authorization: authorization ?? '' }, cache: 'no-store' })
                  .then(async response => response.ok ? await response.json() as SourceOption[] : [])
                  .then(payload => setSources(payload.filter(source => source.enabled)))
                  .catch(() => setSources([]));
              }}/>
          : activeSection === 'front'
            ? <FrontReceipts authorization={authorization ?? ''} language={language} canReceive={isAdmin}/>
          : <>
        <div className="welcome">
          <div><div className="eyebrow">FLOWFORGE ETL</div><h1>{language === 'es' ? 'Ejecuciones' : language === 'fr' ? 'Exécutions' : 'Pipeline executions'}</h1><p>{language === 'es' ? 'Historial y estado real de las solicitudes procesadas por el backend.' : language === 'fr' ? 'Historique et état réel des demandes traitées par le backend.' : 'Real execution history and request state from the backend.'}</p></div>
          {isAdmin && <button className="primary" onClick={() => { setModal(true); setNotice(''); }}><Plus size={16}/>{t('newPipelineRun')}</button>}
        </div>
        <section className="execution-overview" aria-label={language === 'es' ? 'Resumen de archivos' : language === 'fr' ? 'Résumé des fichiers' : 'File outcome summary'}>
          <div className="execution-overview-card"><small>{language === 'es' ? 'Archivos procesados' : language === 'fr' ? 'Fichiers traités' : 'Files processed'}</small><b>{fileTotals.processed}</b></div>
          <div className="execution-overview-card success"><small>{language === 'es' ? 'Completados correctamente' : language === 'fr' ? 'Terminés avec succès' : 'Succeeded'}</small><b>{fileTotals.succeeded}</b></div>
          <div className="execution-overview-card partial"><small>{language === 'es' ? 'Con rechazos parciales' : language === 'fr' ? 'Avec rejets partiels' : 'Partial success'}</small><b>{fileTotals.partial}</b></div>
          <div className="execution-overview-card failed"><small>{language === 'es' ? 'Fallidos' : language === 'fr' ? 'En échec' : 'Failed'}</small><b>{fileTotals.failed}</b></div>
          <p className="execution-overview-note">{language === 'es' ? 'Conteo de las últimas 50 ejecuciones cargadas. Los archivos en cola o en curso no se cuentan todavía.' : language === 'fr' ? 'Comptage des 50 dernières exécutions chargées. Les fichiers en attente ou en cours ne sont pas encore comptés.' : 'Counts from the latest 50 loaded executions. Queued or running files are not counted yet.'}</p>
        </section>
        <div className="panel" style={{ padding: '14px 18px', marginBottom: 14 }}>
          <div className="panel-head"><div><h2>{language === 'es' ? 'Conexión con la API' : language === 'fr' ? 'Connexion à l’API' : 'API connection'}</h2><p>{apiState === 'connected' ? (language === 'es' ? 'Datos obtenidos de /api/executions.' : language === 'fr' ? 'Données récupérées depuis /api/executions.' : 'Data loaded from /api/executions.') : apiState === 'loading' ? (language === 'es' ? 'Conectando con FlowForge API…' : language === 'fr' ? 'Connexion à FlowForge API…' : 'Connecting to FlowForge API…') : (language === 'es' ? 'No se pudo conectar. Comprueba que la API Java esté arrancada.' : language === 'fr' ? 'Connexion impossible. Vérifiez que l’API Java est démarrée.' : 'Could not connect. Check that the Java API is running.')}</p></div><span className={`health-pill api-${apiState}`}>{apiState === 'connected' ? (language === 'es' ? 'Conectada' : language === 'fr' ? 'Connectée' : 'Connected') : apiState === 'loading' ? (language === 'es' ? 'Conectando' : language === 'fr' ? 'Connexion' : 'Connecting') : (language === 'es' ? 'Sin conexión' : language === 'fr' ? 'Déconnectée' : 'Disconnected')}</span></div>
        </div>
        <ExecutionsTable runs={filtered} filter={filter} query={query} selectedRunId={selected?.id ?? null} onFilterChange={setFilter} onQueryChange={setQuery} onSelectRun={setSelected}/>
        <footer>FlowForge ETL <span>•</span>{language === 'es' ? 'Actualización automática cada 5 segundos' : language === 'fr' ? 'Actualisation automatique toutes les 5 secondes' : 'Auto-refresh every 5 seconds'}</footer>
      </>}
      </div>
    </main>
    {selected && <ExecutionDetails run={selected} onClose={() => setSelected(null)}/>}
    <NewExecutionModal open={modal} notice={notice} sources={sources} onClose={() => setModal(false)} onCreate={launch}/>
  </div>;
}
