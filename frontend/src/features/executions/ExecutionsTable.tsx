import { Search } from 'lucide-react';
import { Status } from '../../components/Status';
import type { ExecutionFilter, Run, RunStatus } from './types';
import { useApp } from '../../app/AppProvider';

type ExecutionsTableProps = {
  runs: Run[];
  onSelectRun: (run: Run) => void;
  selectedRunId?: string | null;
  title?: string;
  subtitle?: string;
  /** Status tabs and text search; left out, the table is shown without a toolbar. */
  toolbar?: {
    filter: ExecutionFilter; query: string;
    onFilterChange: (filter: ExecutionFilter) => void; onQueryChange: (query: string) => void;
  };
  emptyMessage?: string;
};

export function ExecutionsTable({ runs, onSelectRun, selectedRunId = null, title, subtitle, toolbar, emptyMessage }: ExecutionsTableProps) {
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
  const percentage = (value?: number, total?: number) => total && total > 0 && value !== undefined ? `${Math.round((value / total) * 1000) / 10}%` : '—';
  return <section className="panel runs-panel">
    <div className="panel-head"><div><h2>{title ?? t('recentExecutions')}</h2><p>{subtitle ?? (language === 'es' ? 'Estado consultado directamente desde la API.' : language === 'fr' ? 'État récupéré directement depuis l’API.' : 'Execution state retrieved directly from the API.')}</p></div></div>
    {toolbar && <div className="run-toolbar">
      <div className="tabs" role="group">{tabs.map(tab => <button key={tab.value} className={toolbar.filter === tab.value ? 'chosen' : ''} aria-pressed={toolbar.filter === tab.value} onClick={() => toolbar.onFilterChange(tab.value)}>{tab.label}</button>)}</div>
      <div className="search"><Search size={15}/><input aria-label={t('searchExecutions')} value={toolbar.query} onChange={e => toolbar.onQueryChange(e.target.value)} placeholder={t('searchExecutions')}/></div>
    </div>}
    <div className="table-wrap"><table><thead><tr>
      <th>{t('execution')}</th><th>{language === 'es' ? 'ARCHIVO' : language === 'fr' ? 'FICHIER' : 'FILE'}</th><th>{t('pipeline')}</th><th>{language === 'es' ? 'FECHA' : language === 'fr' ? 'DATE' : 'DATE'}</th><th>{language === 'es' ? 'REGISTROS' : language === 'fr' ? 'ENREGISTREMENTS' : 'RECORDS'}</th><th>{t('status')}</th>
    </tr></thead><tbody>{runs.map(run => <tr key={run.id} onClick={() => onSelectRun(run)} onKeyDown={event => { if (event.key === 'Enter') onSelectRun(run); }} tabIndex={0} className={selectedRunId === run.id ? 'selected-row' : ''}>
      <td><b className="run-id">{run.id}</b></td><td><span className="file-cell">{run.sourceFile || '—'}</span></td><td>{run.pipeline}</td><td>{run.startedAt ? run.startedAt : run.requestedAt}</td><td><div className="run-record-metrics">{run.totalRecords !== undefined && ['Succeeded', 'PartialSuccess', 'Failed'].includes(run.status) ? <><div className="run-record-counts"><span className="good">{run.validRecords ?? 0} {language === 'es' ? 'buenos' : language === 'fr' ? 'valides' : 'valid'}</span><span className="bad">{run.rejectedRecords ?? 0} {language === 'es' ? 'malos' : language === 'fr' ? 'rejetés' : 'rejected'}</span></div><div className="run-record-bar" role="img" aria-label={`${percentage(run.validRecords, run.totalRecords)} valid, ${percentage(run.rejectedRecords, run.totalRecords)} rejected`}><span className="good-fill" style={{ width: `${run.totalRecords > 0 ? ((run.validRecords ?? 0) / run.totalRecords) * 100 : 0}%` }}/><span className="bad-fill" style={{ width: `${run.totalRecords > 0 ? ((run.rejectedRecords ?? 0) / run.totalRecords) * 100 : 0}%` }}/></div><small>{run.totalRecords} {language === 'es' ? 'total' : language === 'fr' ? 'au total' : 'total'} · {percentage(run.validRecords, run.totalRecords)} / {percentage(run.rejectedRecords, run.totalRecords)}</small></> : <span className="run-record-pending">—</span>}</div></td><td><Status status={run.status}/></td>
    </tr>)}</tbody></table>{runs.length === 0 && <div className="empty">{emptyMessage ?? t('noExecutions')}</div>}</div>
  </section>;
}
