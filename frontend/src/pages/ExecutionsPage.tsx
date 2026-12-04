import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useApp } from '../app/AppProvider';
import { formatDateTime, pick } from '../app/i18n';
import { executionsApi } from '../api/endpoints';
import { useApiResource } from '../hooks/useApiResource';
import { ExecutionsTable } from '../features/executions/ExecutionsTable';
import { toApiStatus, toRun } from '../features/executions/mapping';
import type { ExecutionFilter } from '../features/executions/types';
import { UploadLauncher } from '../features/executions/UploadLauncher';
import { LoadError, PageHeader } from './PageStates';

const copy = {
  en: { eyebrow: 'FLOWFORGE ETL', title: 'Pipeline executions', intro: 'Running and recent requests, refreshed every 5 seconds. Use History to search older ones.', footer: 'Latest 50 requests for the selected status · auto-refresh every 5 seconds' },
  es: { eyebrow: 'FLOWFORGE ETL', title: 'Ejecuciones', intro: 'Solicitudes en curso y recientes, actualizadas cada 5 segundos. Usa el Historial para buscar las anteriores.', footer: 'Últimas 50 solicitudes del estado elegido · actualización automática cada 5 segundos' },
  fr: { eyebrow: 'FLOWFORGE ETL', title: 'Exécutions', intro: 'Demandes en cours et récentes, actualisées toutes les 5 secondes. Utilisez l’Historique pour les plus anciennes.', footer: '50 dernières demandes pour l’état choisi · actualisation toutes les 5 secondes' },
};

export function ExecutionsPage() {
  const { language } = useApp();
  const words = pick(language, copy);
  const navigate = useNavigate();
  const [filter, setFilter] = useState<ExecutionFilter>('All runs');
  const [query, setQuery] = useState('');

  // The status tab filters on the server; the text box only narrows the rows already shown.
  const status = filter === 'All runs' ? undefined : toApiStatus(filter);
  const executions = useApiResource(`executions:${status ?? 'all'}`,
    signal => executionsApi.search({ status, size: 50 }, { signal }), { refreshMs: 5000 });

  const runs = useMemo(() => (executions.data?.items ?? [])
    .map(item => toRun(item, value => formatDateTime(value, language)))
    .filter(run => [run.id, run.pipeline, run.sourceFile ?? '', run.status].join(' ')
      .toLowerCase().includes(query.trim().toLowerCase())), [executions.data, language, query]);

  return <>
    <PageHeader eyebrow={words.eyebrow} title={words.title} intro={words.intro} actions={<UploadLauncher/>}/>
    {executions.error && <LoadError error={executions.error} onRetry={executions.reload}/>}
    <ExecutionsTable runs={runs} onSelectRun={run => navigate(`/executions/${run.id}`)}
      toolbar={{ filter, query, onFilterChange: setFilter, onQueryChange: setQuery }}/>
    <footer>{words.footer}</footer>
  </>;
}
