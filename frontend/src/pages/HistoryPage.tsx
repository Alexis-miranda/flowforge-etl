import { useState, type FormEvent } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { useApp } from '../app/AppProvider';
import { formatDateTime, pick } from '../app/i18n';
import { executionsApi, pipelinesApi } from '../api/endpoints';
import type { ExecutionSearch } from '../api/types';
import { useApiResource } from '../hooks/useApiResource';
import { ExecutionsTable } from '../features/executions/ExecutionsTable';
import { toRun } from '../features/executions/mapping';
import { LoadError, PageHeader } from './PageStates';

const PAGE_SIZE = 20;
const STATUSES = ['QUEUED', 'DISPATCHED', 'RUNNING', 'SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED'];

const copy = {
  en: { eyebrow: 'HISTORY', title: 'Execution history', intro: 'Search every request by status, pipeline and date. The filters are part of the link, so a search can be shared.', status: 'Status', pipeline: 'Pipeline', from: 'From', to: 'To', any: 'Any', apply: 'Search', clear: 'Clear', results: 'results', page: 'Page', of: 'of', previous: 'Previous', next: 'Next', empty: 'No executions match these filters.' },
  es: { eyebrow: 'HISTORIAL', title: 'Historial de ejecuciones', intro: 'Busca cualquier solicitud por estado, pipeline y fecha. Los filtros forman parte del enlace, así que una búsqueda se puede compartir.', status: 'Estado', pipeline: 'Pipeline', from: 'Desde', to: 'Hasta', any: 'Cualquiera', apply: 'Buscar', clear: 'Limpiar', results: 'resultados', page: 'Página', of: 'de', previous: 'Anterior', next: 'Siguiente', empty: 'Ninguna ejecución coincide con estos filtros.' },
  fr: { eyebrow: 'HISTORIQUE', title: 'Historique des exécutions', intro: 'Recherchez chaque demande par état, pipeline et date. Les filtres font partie du lien : une recherche peut être partagée.', status: 'État', pipeline: 'Pipeline', from: 'Du', to: 'Au', any: 'Tous', apply: 'Rechercher', clear: 'Effacer', results: 'résultats', page: 'Page', of: 'sur', previous: 'Précédente', next: 'Suivante', empty: 'Aucune exécution ne correspond à ces filtres.' },
};

/**
 * Turns the URL's filters into an API search. Dates are local calendar days: "to" is
 * inclusive for the user, so the API gets the start of the following day as its exclusive bound.
 */
export function criteriaFromParams(params: URLSearchParams): ExecutionSearch {
  const localDay = (value: string | null, plusDays = 0) => {
    if (!value) return undefined;
    const date = new Date(`${value}T00:00:00`);
    if (Number.isNaN(date.getTime())) return undefined;
    date.setDate(date.getDate() + plusDays);
    return date.toISOString();
  };
  const page = Number.parseInt(params.get('page') ?? '0', 10);
  return {
    status: params.get('status') || undefined,
    pipeline: params.get('pipeline') || undefined,
    from: localDay(params.get('from')),
    to: localDay(params.get('to'), 1),
    page: Number.isFinite(page) && page > 0 ? page : 0,
    size: PAGE_SIZE,
  };
}

export function HistoryPage() {
  const { language } = useApp();
  const words = pick(language, copy);
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [form, setForm] = useState({
    status: params.get('status') ?? '', pipeline: params.get('pipeline') ?? '',
    from: params.get('from') ?? '', to: params.get('to') ?? '',
  });

  const criteria = criteriaFromParams(params);
  const results = useApiResource(`history:${params.toString()}`,
    signal => executionsApi.search(criteria, { signal }));
  const pipelines = useApiResource('pipelines', signal => pipelinesApi.list({ signal }));

  const apply = (event: FormEvent) => {
    event.preventDefault();
    const next = new URLSearchParams();
    for (const [key, value] of Object.entries(form)) if (value) next.set(key, value);
    setParams(next);
  };
  const goToPage = (page: number) => {
    const next = new URLSearchParams(params);
    if (page > 0) next.set('page', String(page)); else next.delete('page');
    setParams(next);
  };

  const page = results.data;
  const totalPages = page ? Math.max(1, Math.ceil(page.totalItems / page.size)) : 1;
  const runs = (page?.items ?? []).map(item => toRun(item, value => formatDateTime(value, language)));

  return <>
    <PageHeader eyebrow={words.eyebrow} title={words.title} intro={words.intro}/>
    <form className="panel history-filters" onSubmit={apply} aria-label={words.title}>
      <label>{words.status}
        <select className="form-input" value={form.status} onChange={event => setForm({ ...form, status: event.target.value })}>
          <option value="">{words.any}</option>
          {STATUSES.map(status => <option key={status} value={status}>{status}</option>)}
        </select>
      </label>
      <label>{words.pipeline}
        <select className="form-input" value={form.pipeline} onChange={event => setForm({ ...form, pipeline: event.target.value })}>
          <option value="">{words.any}</option>
          {(pipelines.data ?? []).map(item => <option key={item.pipeline.type} value={item.pipeline.type}>{item.pipeline.name}</option>)}
        </select>
      </label>
      <label>{words.from}<input className="form-input" type="date" value={form.from} onChange={event => setForm({ ...form, from: event.target.value })}/></label>
      <label>{words.to}<input className="form-input" type="date" value={form.to} onChange={event => setForm({ ...form, to: event.target.value })}/></label>
      <div className="history-actions">
        <button className="primary" type="submit">{words.apply}</button>
        <button className="secondary" type="button" onClick={() => { setForm({ status: '', pipeline: '', from: '', to: '' }); setParams(new URLSearchParams()); }}>{words.clear}</button>
      </div>
    </form>
    {results.error && <LoadError error={results.error} onRetry={results.reload}/>}
    <ExecutionsTable runs={runs} title={words.title}
      subtitle={page ? `${page.totalItems} ${words.results}` : '…'} emptyMessage={words.empty}
      onSelectRun={run => navigate(`/executions/${run.id}`)}/>
    <nav className="pagination" aria-label={`${words.page}`}>
      <button className="secondary" disabled={!page || page.page === 0} onClick={() => goToPage((page?.page ?? 1) - 1)}>{words.previous}</button>
      <span>{words.page} {(page?.page ?? 0) + 1} {words.of} {totalPages}</span>
      <button className="secondary" disabled={!page || page.page + 1 >= totalPages} onClick={() => goToPage((page?.page ?? 0) + 1)}>{words.next}</button>
    </nav>
  </>;
}
