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
  const pickText = (en: string, es: string, fr: string) => language === 'es' ? es : language === 'fr' ? fr : en;
  const finished = (run: Run) => run.totalRecords !== undefined && ['Succeeded', 'PartialSuccess', 'Failed'].includes(run.status);
  const rejectionRate = (run: Run) => run.totalRecords && run.totalRecords > 0
    ? `${(((run.rejectedRecords ?? 0) / run.totalRecords) * 100).toFixed(1)}%` : '—';
  const count = (value: number | undefined) => (value ?? 0).toLocaleString(language === 'es' ? 'es-ES' : language === 'fr' ? 'fr-FR' : 'en-GB');
  return <section className="panel runs-panel">
    <div className="panel-head"><div><h2>{title ?? t('recentExecutions')}</h2><p>{subtitle ?? (language === 'es' ? 'Estado consultado directamente desde la API.' : language === 'fr' ? 'État récupéré directement depuis l’API.' : 'Execution state retrieved directly from the API.')}</p></div></div>
    {toolbar && <div className="run-toolbar">
      <div className="tabs" role="group">{tabs.map(tab => <button key={tab.value} className={toolbar.filter === tab.value ? 'chosen' : ''} aria-pressed={toolbar.filter === tab.value} onClick={() => toolbar.onFilterChange(tab.value)}>{tab.label}</button>)}</div>
      <div className="search"><Search size={15}/><input aria-label={t('searchExecutions')} value={toolbar.query} onChange={e => toolbar.onQueryChange(e.target.value)} placeholder={t('searchExecutions')}/></div>
    </div>}
    <div className="table-wrap"><table><thead><tr>
      <th>{t('execution')}</th>
      <th>{pickText('File', 'Archivo', 'Fichier')}</th>
      <th>{t('pipeline')}</th>
      <th>{pickText('Date', 'Fecha', 'Date')}</th>
      <th className="num">{pickText('Records', 'Registros', 'Enregistrements')}</th>
      <th className="num">{pickText('Accepted', 'Aceptados', 'Acceptés')}</th>
      <th className="num">{pickText('Rejected', 'Rechazados', 'Rejetés')}</th>
      <th className="num">{pickText('Rejection', 'Rechazo', 'Rejet')}</th>
      <th>{t('status')}</th>
    </tr></thead><tbody>{runs.map(run => {
      const done = finished(run);
      return <tr key={run.id} onClick={() => onSelectRun(run)} onKeyDown={event => { if (event.key === 'Enter') onSelectRun(run); }} tabIndex={0} className={selectedRunId === run.id ? 'selected-row' : ''}>
        {/* The short reference keeps the table scannable; the full id stays in the tooltip and the detail view. */}
        <td><span className="run-id" title={run.id}>{run.id.slice(0, 8)}</span></td>
        <td><span className="file-cell">{run.sourceFile || '—'}</span></td>
        <td>{run.pipeline}</td>
        <td>{run.startedAt ? run.startedAt : run.requestedAt}</td>
        <td className="num">{done ? count(run.totalRecords) : <span className="cell-muted">—</span>}</td>
        <td className="num">{done ? count(run.validRecords) : <span className="cell-muted">—</span>}</td>
        <td className={`num ${done && (run.rejectedRecords ?? 0) > 0 ? 'cell-err' : ''}`}>{done ? count(run.rejectedRecords) : <span className="cell-muted">—</span>}</td>
        <td className="num">{done ? rejectionRate(run) : <span className="cell-muted">—</span>}</td>
        <td><Status status={run.status}/></td>
      </tr>;
    })}</tbody></table>{runs.length === 0 && <div className="empty">{emptyMessage ?? t('noExecutions')}</div>}</div>
  </section>;
}
