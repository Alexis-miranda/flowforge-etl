import { useEffect, useState } from 'react';
import { AlertCircle, CheckCircle2, Clock3, X } from 'lucide-react';
import { Status } from '../../components/Status';
import type { Run } from './types';
import { useApp } from '../../app/AppProvider';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';
type PersistedStep = { stepId: string; status: string; startedAt?: string | null; finishedAt?: string | null; failureClassification?: string | null };

type ExecutionDetailsProps = { run: Run; onClose: () => void };

export function ExecutionDetails({ run, onClose }: ExecutionDetailsProps) {
  const { t, language } = useApp();
  const [steps, setSteps] = useState<PersistedStep[]>([]);
  const [stepsState, setStepsState] = useState<'loading' | 'loaded' | 'error'>('loading');

  useEffect(() => {
    const controller = new AbortController();
    setStepsState('loading');
    fetch(`${API_BASE}/api/executions/${encodeURIComponent(run.id)}/steps`, { signal: controller.signal })
      .then(response => {
        if (!response.ok) throw new Error(`API responded ${response.status}`);
        return response.json();
      })
      .then(payload => {
        setSteps(Array.isArray(payload.steps) ? payload.steps : []);
        setStepsState('loaded');
      })
      .catch(error => {
        if (!(error instanceof Error) || error.name !== 'AbortError') setStepsState('error');
      });
    return () => controller.abort();
  }, [run.id]);

  const dateLabel = (value: string | null) => value
    ? new Date(value).toLocaleString()
    : (language === 'es' ? 'Todavía no disponible' : language === 'fr' ? 'Pas encore disponible' : 'Not available yet');

  return <aside className="detail-drawer" aria-label={t('closeDetails')}>
    <button className="close-detail" onClick={onClose} aria-label={t('close')}><X size={16}/></button>
    <div className="eyebrow">{t('executionDetail')}</div>
    <h2>{run.id}</h2>
    <Status status={run.status}/>
    <div className="detail-source"><small>{t('pipeline')}</small><b>{run.pipeline}</b></div>
    <div className="detail-source"><small>{language === 'es' ? 'SOLICITADA' : language === 'fr' ? 'DEMANDÉE' : 'REQUESTED'}</small><b>{run.requestedAt}</b></div>
    <div className="detail-source"><small>{language === 'es' ? 'INICIO REAL' : language === 'fr' ? 'DÉBUT RÉEL' : 'ACTUAL START'}</small><b>{dateLabel(run.startedAt)}</b></div>
    <div className="detail-source"><small>{language === 'es' ? 'FINALIZACIÓN' : language === 'fr' ? 'TERMINÉE' : 'FINISHED'}</small><b>{dateLabel(run.finishedAt)}</b></div>
    {run.errorMessage && <div className="detail-info"><AlertCircle size={16}/>{run.errorMessage}</div>}
    <div className="detail-title">{language === 'es' ? 'Pasos registrados' : language === 'fr' ? 'Étapes enregistrées' : 'Persisted steps'}</div>
    {stepsState === 'loading' && <div className="empty">{language === 'es' ? 'Consultando pasos…' : 'Loading steps…'}</div>}
    {stepsState === 'error' && <div className="empty">{language === 'es' ? 'No se pudieron consultar los pasos.' : 'Could not load execution steps.'}</div>}
    {stepsState === 'loaded' && steps.length === 0 && <div className="empty">{language === 'es' ? 'El worker todavía no ha registrado pasos.' : 'The worker has not recorded any steps yet.'}</div>}
    {steps.map(step => <div className="detail-step" key={step.stepId}>
      <span className={'step-check ' + (step.status === 'FAILED' ? 'fail' : '')}>{step.status === 'SUCCEEDED' ? <CheckCircle2 size={13}/> : step.status === 'FAILED' ? <AlertCircle size={13}/> : <Clock3 size={13}/>}</span>
      <div><b>{step.stepId}</b><small>{step.status}{step.failureClassification ? ` · ${step.failureClassification}` : ''}</small><small>{step.startedAt ? new Date(step.startedAt).toLocaleString() : ''}{step.finishedAt ? ` → ${new Date(step.finishedAt).toLocaleString()}` : ''}</small></div>
    </div>)}
  </aside>;
}
