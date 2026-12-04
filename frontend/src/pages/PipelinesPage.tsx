import { Link } from 'react-router-dom';
import { Workflow } from 'lucide-react';
import { useApp } from '../app/AppProvider';
import { formatDateTime, pick } from '../app/i18n';
import { pipelinesApi } from '../api/endpoints';
import { useApiResource } from '../hooks/useApiResource';
import { Status } from '../components/Status';
import { toRunStatus } from '../features/executions/mapping';
import { UploadLauncher } from '../features/executions/UploadLauncher';
import { Loading, LoadError, PageHeader } from './PageStates';

const copy = {
  en: { eyebrow: 'CATALOGUE', title: 'Pipelines', intro: 'Pipelines this deployment can run and the parameters each one takes.', parameters: 'Parameters', name: 'Name', required: 'Required', optional: 'Optional', description: 'Description', latest: 'Latest execution', never: 'Never run', open: 'Open', empty: 'No pipelines are registered.' },
  es: { eyebrow: 'CATÁLOGO', title: 'Pipelines', intro: 'Pipelines que este despliegue puede ejecutar y los parámetros de cada uno.', parameters: 'Parámetros', name: 'Nombre', required: 'Obligatorio', optional: 'Opcional', description: 'Descripción', latest: 'Última ejecución', never: 'Nunca ejecutado', open: 'Abrir', empty: 'No hay pipelines registrados.' },
  fr: { eyebrow: 'CATALOGUE', title: 'Pipelines', intro: 'Pipelines que ce déploiement peut exécuter et leurs paramètres.', parameters: 'Paramètres', name: 'Nom', required: 'Obligatoire', optional: 'Facultatif', description: 'Description', latest: 'Dernière exécution', never: 'Jamais exécuté', open: 'Ouvrir', empty: 'Aucun pipeline enregistré.' },
};

export function PipelinesPage() {
  const { language } = useApp();
  const words = pick(language, copy);
  const pipelines = useApiResource('pipelines', signal => pipelinesApi.list({ signal }), { refreshMs: 15000 });

  return <>
    <PageHeader eyebrow={words.eyebrow} title={words.title} intro={words.intro} actions={<UploadLauncher/>}/>
    {pipelines.loading ? <Loading/> : pipelines.error && !pipelines.data
      ? <LoadError error={pipelines.error} onRetry={pipelines.reload}/>
      : (pipelines.data ?? []).length === 0 ? <div className="empty">{words.empty}</div>
        : (pipelines.data ?? []).map(({ pipeline, latestExecution }) => <section className="panel pipeline-card" key={pipeline.type}>
          <div className="panel-head">
            <div><h2><Workflow size={15}/> {pipeline.name}</h2><p>{pipeline.description}</p>
              <p className="pipeline-ids"><code>{pipeline.type}</code> · <code>{pipeline.definitionId}</code></p></div>
            <div className="pipeline-latest">
              <small>{words.latest}</small>
              {latestExecution
                ? <Link to={`/executions/${latestExecution.executionId}`}>
                    <Status status={toRunStatus(latestExecution.status, latestExecution.startedAt)}/>
                    <span>{formatDateTime(latestExecution.requestedAt, language)}</span></Link>
                : <span>{words.never}</span>}
            </div>
          </div>
          <h3 className="pipeline-subtitle">{words.parameters}</h3>
          <div className="table-wrap"><table><thead><tr><th>{words.name}</th><th>{words.required}</th><th>{words.description}</th></tr></thead>
            <tbody>{pipeline.parameters.map(parameter => <tr key={parameter.name} className="static-row">
              <td><code>{parameter.name}</code></td>
              <td>{parameter.required ? words.required : words.optional}</td>
              <td className="wrap-cell">{parameter.description}</td>
            </tr>)}</tbody></table></div>
        </section>)}
  </>;
}
