import { Search } from 'lucide-react';
import { Status } from '../../components/Status';
import type { ExecutionFilter, Run, RunStatus } from './types';
import { useApp } from '../../app/AppProvider';

type ExecutionsTableProps = {
  runs: Run[]; filter: ExecutionFilter; query: string; selectedRunId: string | null;
  onFilterChange: (filter: ExecutionFilter) => void; onQueryChange: (query: string) => void;
  onSelectRun: (run: Run) => void;
};

export function ExecutionsTable({ runs, filter, query, selectedRunId, onFilterChange, onQueryChange, onSelectRun }: ExecutionsTableProps) {
  const { t, language } = useApp();
  const statusFilters: RunStatus[] = ['Queued', 'Dispatched', 'Running', 'Succeeded', 'PartialSuccess', 'Failed'];
  const label = (status: RunStatus) => status === 'Queued'
    ? (language === 'es' ? 'En cola' : language === 'fr' ? 'En attente' : 'Queued')
    : status === 'Dispatched'
      ? (language === 'es' ? 'Enviado' : language === 'fr' ? 'Envoyé' : 'Dispatched')
      : status === 'Running' ? t('running')
        : status === 'Succeeded' ? t('succeeded')
          : status === 'PartialSuccess' ? (language === 'es' ? 'Éxito parcial' : language === 'fr' ? 'Succès partiel' : 'Partial success')
            : t('statusFailed');
  const tabs: { value: ExecutionFilter; label: string }[] = [
    { value: 'All runs', label: t('allRuns') },
    ...statusFilters.map(status => ({ value: status as ExecutionFilter, label: label(status) })),
  ];
  return <section className="panel runs-panel">
    <div className="panel-head"><div><h2>{t('recentExecutions')}</h2><p>{language === 'es' ? 'Estado consultado directamente desde la API.' : language === 'fr' ? 'État récupéré directement depuis l’API.' : 'Execution state retrieved directly from the API.'}</p></div></div>
    <div className="run-toolbar">
      <div className="tabs">{tabs.map(tab => <button key={tab.value} className={filter === tab.value ? 'chosen' : ''} aria-pressed={filter === tab.value} onClick={() => onFilterChange(tab.value)}>{tab.label}</button>)}</div>
      <div className="search"><Search size={15}/><input aria-label={t('searchExecutions')} value={query} onChange={e => onQueryChange(e.target.value)} placeholder={t('searchExecutions')}/></div>
    </div>
    <div className="table-wrap"><table><thead><tr>
      <th>{t('execution')}</th><th>{language === 'es' ? 'ARCHIVO' : language === 'fr' ? 'FICHIER' : 'FILE'}</th><th>{t('pipeline')}</th><th>{language === 'es' ? 'FECHA' : language === 'fr' ? 'DATE' : 'DATE'}</th><th>{t('status')}</th>
    </tr></thead><tbody>{runs.map(run => <tr key={run.id} onClick={() => onSelectRun(run)} className={selectedRunId === run.id ? 'selected-row' : ''}>
      <td><b className="run-id">{run.id}</b></td><td><span className="file-cell">{run.sourceFile || '—'}</span></td><td>{run.pipeline}</td><td>{run.startedAt ? run.startedAt : run.requestedAt}</td><td><Status status={run.status}/></td>
    </tr>)}</tbody></table>{runs.length === 0 && <div className="empty">{t('noExecutions')}</div>}</div>
  </section>;
}
