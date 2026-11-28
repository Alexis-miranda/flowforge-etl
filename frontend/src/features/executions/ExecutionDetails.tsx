import { useEffect, useState } from 'react';
import { AlertCircle, CheckCircle2, Clock3, FileText, X } from 'lucide-react';
import { Status } from '../../components/Status';
import type { Run } from './types';
import { useApp } from '../../app/AppProvider';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

type PersistedStep = {
  stepId: string;
  status: string;
  startedAt?: string | number | null;
  finishedAt?: string | number | null;
  failureClassification?: string | null;
};

type ExecutionDetailsProps = { run: Run; onClose: () => void };

function formatStepDate(value: string | number | null | undefined): string {
  if (value === null || value === undefined || value === '') return '';
  const isNumeric = typeof value === 'number' || /^\d+(\.\d+)?$/.test(String(value));
  const raw = Number(value);
  const date = new Date(isNumeric ? raw * (Math.abs(raw) < 1e12 ? 1000 : 1) : String(value));
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString();
}

export function ExecutionDetails({ run, onClose }: ExecutionDetailsProps) {
  const { t, language } = useApp();
  const [steps, setSteps] = useState<PersistedStep[]>([]);
  const [stepsState, setStepsState] = useState<'loading' | 'loaded' | 'error'>('loading');

  const words = language === 'es'
    ? { file: 'ARCHIVO DE ORIGEN', failedAt: 'PROCESO FALLIDO', requested: 'SOLICITADA', started: 'INICIO REAL', finished: 'FINALIZACIÓN', reason: '¿POR QUÉ FALLÓ?', steps: 'Historial de procesos', loading: 'Consultando pasos…', loadError: 'No se pudieron consultar los pasos.', noSteps: 'Todavía no hay pasos registrados.', unavailable: 'Todavía no disponible' }
    : language === 'fr'
      ? { file: 'FICHIER SOURCE', failedAt: 'ÉTAPE EN ÉCHEC', requested: 'DEMANDÉE', started: 'DÉBUT RÉEL', finished: 'TERMINÉE', reason: 'POURQUOI CET ÉCHEC ?', steps: 'Historique des étapes', loading: 'Chargement des étapes…', loadError: 'Impossible de charger les étapes.', noSteps: 'Aucune étape enregistrée.', unavailable: 'Pas encore disponible' }
      : { file: 'SOURCE FILE', failedAt: 'FAILED STEP', requested: 'REQUESTED', started: 'ACTUAL START', finished: 'FINISHED', reason: 'WHY DID IT FAIL?', steps: 'Step history', loading: 'Loading steps…', loadError: 'Could not load execution steps.', noSteps: 'No steps have been recorded yet.', unavailable: 'Not available yet' };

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

  const dateLabel = (value: string | null) => value || words.unavailable;

  return <aside className="detail-drawer" aria-label={t('closeDetails')}>
    <button className="close-detail" onClick={onClose} aria-label={t('close')}><X size={16}/></button>
    <div className="eyebrow">{t('executionDetail')}</div>
    <h2>{run.id}</h2>
    <Status status={run.status}/>
    <div className="detail-source"><small>{words.file}</small><b className="source-file-value"><FileText size={14}/>{run.sourceFile || '—'}</b></div>
    <div className="detail-source"><small>{t('pipeline')}</small><b>{run.pipeline}</b></div>
    <div className="detail-source"><small>{words.requested}</small><b>{run.requestedAt}</b></div>
    <div className="detail-source"><small>{words.started}</small><b>{dateLabel(run.startedAt)}</b></div>
    <div className="detail-source"><small>{words.finished}</small><b>{dateLabel(run.finishedAt)}</b></div>
    {run.failedStepId && <div className="detail-source failed-step-source"><small>{words.failedAt}</small><b>{run.failedStepId}</b></div>}
    {run.errorMessage && <div className="detail-info failure-reason"><div><b>{words.reason}</b><p>{run.errorMessage}</p></div></div>}
    <div className="detail-title">{words.steps}</div>
    {stepsState === 'loading' && <div className="empty">{words.loading}</div>}
    {stepsState === 'error' && <div className="empty">{words.loadError}</div>}
    {stepsState === 'loaded' && steps.length === 0 && <div className="empty">{words.noSteps}</div>}
    {steps.map(step => {
      const failed = step.status === 'FAILED' || step.stepId === run.failedStepId;
      return <div className={'detail-step' + (failed ? ' failed-detail-step' : '')} key={step.stepId}>
        <span className={'step-check ' + (failed ? 'fail' : '')}>{step.status === 'SUCCEEDED' ? <CheckCircle2 size={13}/> : failed ? <AlertCircle size={13}/> : <Clock3 size={13}/>}</span>
        <div>
          <b>{step.stepId}</b>
          <small>{step.status}{step.failureClassification ? ` · ${step.failureClassification}` : ''}</small>
          <small>{formatStepDate(step.startedAt)}{step.finishedAt != null ? ` → ${formatStepDate(step.finishedAt)}` : ''}</small>
          {failed && run.errorMessage && <small className="step-error-message">{run.errorMessage}</small>}
        </div>
      </div>;
    })}
  </aside>;
}
