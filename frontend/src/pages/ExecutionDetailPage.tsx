import { useNavigate, useParams } from 'react-router-dom';
import { useApp } from '../app/AppProvider';
import { formatDateTime } from '../app/i18n';
import { executionsApi } from '../api/endpoints';
import { useApiResource } from '../hooks/useApiResource';
import { ExecutionDetails } from '../features/executions/ExecutionDetails';
import { FINISHED, toRun, toRunStatus } from '../features/executions/mapping';
import { Loading, LoadError } from './PageStates';

/** /executions/:id — a shareable link to one execution. Polls until it finishes. */
export function ExecutionDetailPage() {
  const { id = '' } = useParams();
  const { language } = useApp();
  const navigate = useNavigate();
  const execution = useApiResource(`execution:${id}`, signal => executionsApi.get(id, { signal }), {
    refreshMs: 5000,
  });
  const finished = execution.data && FINISHED.includes(toRunStatus(execution.data.status, execution.data.startedAt));

  if (execution.loading) return <Loading/>;
  if (!execution.data) return <LoadError error={execution.error ?? new Error('')} onRetry={execution.reload}/>;

  const run = toRun(execution.data, value => formatDateTime(value, language));
  const close = () => navigate('/executions');
  return <>
    {execution.error && !finished && <LoadError error={execution.error}/>}
    <ExecutionDetails run={run} onClose={close} resultsHref={`/executions/${run.id}/results`}/>
  </>;
}
