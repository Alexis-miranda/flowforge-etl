import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useApp } from '../app/AppProvider';
import { formatDateTime, locale, pick } from '../app/i18n';
import { executionsApi, systemApi } from '../api/endpoints';
import { useApiResource } from '../hooks/useApiResource';
import { ExecutionsTable } from '../features/executions/ExecutionsTable';
import { toRun } from '../features/executions/mapping';
import { UploadLauncher } from '../features/executions/UploadLauncher';
import { LoadError, PageHeader } from './PageStates';

const copy = {
  en: { eyebrow: 'OPERATIONS OVERVIEW', title: 'Overview', intro: 'Last 7 days of executions and what is waiting to run.', executions: 'Executions', succeeded: 'Succeeded', partial: 'Partial success', failed: 'Failed', records: 'Records processed', rejection: 'Rejection rate', backlog: 'Processing backlog', pending: 'Requests waiting for a worker', running: 'Running now', oldest: 'Oldest waiting since', none: 'Nothing waiting', latest: 'Latest executions', latestHint: 'The five most recent requests.', all: 'See all executions', refresh: 'Refreshed every 10 seconds' },
  es: { eyebrow: 'RESUMEN DE OPERACIONES', title: 'Resumen', intro: 'Ejecuciones de los últimos 7 días y lo que está pendiente.', executions: 'Ejecuciones', succeeded: 'Correctas', partial: 'Éxito parcial', failed: 'Fallidas', records: 'Registros procesados', rejection: 'Tasa de rechazo', backlog: 'Cola de procesamiento', pending: 'Solicitudes esperando a un worker', running: 'En curso ahora', oldest: 'La más antigua espera desde', none: 'Nada pendiente', latest: 'Últimas ejecuciones', latestHint: 'Las cinco solicitudes más recientes.', all: 'Ver todas las ejecuciones', refresh: 'Se actualiza cada 10 segundos' },
  fr: { eyebrow: 'VUE D’ENSEMBLE DES OPÉRATIONS', title: 'Vue d’ensemble', intro: 'Exécutions des 7 derniers jours et travail en attente.', executions: 'Exécutions', succeeded: 'Réussies', partial: 'Succès partiel', failed: 'Échouées', records: 'Enregistrements traités', rejection: 'Taux de rejet', backlog: 'File de traitement', pending: 'Demandes en attente d’un worker', running: 'En cours', oldest: 'La plus ancienne attend depuis', none: 'Rien en attente', latest: 'Dernières exécutions', latestHint: 'Les cinq demandes les plus récentes.', all: 'Voir toutes les exécutions', refresh: 'Actualisé toutes les 10 secondes' },
};

const WEEK_MS = 7 * 24 * 60 * 60 * 1000;

export function DashboardPage() {
  const { language } = useApp();
  const words = pick(language, copy);
  const navigate = useNavigate();
  // Fixed when the page opens so the statistics key does not change on every render.
  const [from] = useState(() => new Date(Date.now() - WEEK_MS).toISOString());

  const statistics = useApiResource(`stats:${from}`, signal => executionsApi.statistics({ from }, { signal }), { refreshMs: 10000 });
  const latest = useApiResource('latest-5', signal => executionsApi.search({ size: 5 }, { signal }), { refreshMs: 10000 });
  const system = useApiResource('dashboard-system', signal => systemApi.info({ signal }), { refreshMs: 10000 });

  const stats = statistics.data;
  const count = (status: string) => stats?.byStatus[status] ?? 0;
  const backlog = system.data?.backlog;
  const runs = (latest.data?.items ?? []).map(item => toRun(item, value => formatDateTime(value, language)));

  return <>
    <PageHeader eyebrow={words.eyebrow} title={words.title} intro={words.intro} actions={<UploadLauncher/>}/>
    {statistics.error && <LoadError error={statistics.error} onRetry={statistics.reload}/>}
    <section className="execution-overview" aria-label={words.title}>
      <div className="execution-overview-card"><small>{words.executions}</small><b>{stats ? stats.executions : '—'}</b></div>
      <div className="execution-overview-card success"><small>{words.succeeded}</small><b>{stats ? count('SUCCEEDED') : '—'}</b></div>
      <div className="execution-overview-card partial"><small>{words.partial}</small><b>{stats ? count('PARTIAL_SUCCESS') : '—'}</b></div>
      <div className="execution-overview-card failed"><small>{words.failed}</small><b>{stats ? count('FAILED') : '—'}</b></div>
      <div className="execution-overview-card"><small>{words.records}</small><b>{stats ? stats.totalRecords.toLocaleString(locale(language)) : '—'}</b></div>
      <div className="execution-overview-card"><small>{words.rejection}</small><b>{stats ? `${(stats.rejectionRate * 100).toFixed(1)}%` : '—'}</b></div>
    </section>
    <section className="panel backlog-panel" aria-label={words.backlog}>
      <div className="panel-head"><div><h2>{words.backlog}</h2>
        <p>{backlog && backlog.oldestPendingRequestAt
          ? `${words.oldest} ${formatDateTime(backlog.oldestPendingRequestAt, language)}`
          : words.none}</p></div></div>
      {system.error ? <LoadError error={system.error}/> : <div className="backlog-grid">
        <div><small>{words.pending}</small><b>{backlog ? backlog.pendingRequests : '—'}</b></div>
        <div><small>{words.running}</small><b>{backlog ? backlog.runningExecutions : '—'}</b></div>
      </div>}
    </section>
    {latest.error && <LoadError error={latest.error} onRetry={latest.reload}/>}
    <ExecutionsTable runs={runs} title={words.latest} subtitle={words.latestHint}
      onSelectRun={run => navigate(`/executions/${run.id}`)}/>
    <footer><Link to="/executions">{words.all}</Link> <span>•</span>{words.refresh}</footer>
  </>;
}
