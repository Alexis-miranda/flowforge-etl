import { useEffect, useMemo, useState } from 'react';
import { AlertCircle, CheckCircle2, Clock3, Database, FileSearch, FileText, LoaderCircle, Send, ShieldCheck, SlidersHorizontal, X } from 'lucide-react';
import { Status } from '../../components/Status';
import type { Run } from './types';
import { useApp } from '../../app/AppProvider';
import { useAuth } from '../../auth/AuthProvider';
import './ExecutionFlow.css';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

type PersistedStep = {
  stepId: string;
  status: string;
  startedAt?: string | number | null;
  finishedAt?: string | number | null;
  failureClassification?: string | null;
  errorMessage?: string | null;
  skipReason?: string | null;
};

type RejectedCashRow = {
  sourceRowNumber: number;
  accountCode?: string | null;
  adjustmentId?: string | null;
  currency?: string | null;
  amount?: string | null;
  rawRecord?: string | null;
  rejectionReason: string;
};

type PersistedCashRow = {
  sourceRowNumber: number;
  accountCode?: string | null;
  adjustmentId?: string | null;
  currency?: string | null;
  amount?: string | null;
  rawRecord?: string | null;
  processingStatus: string;
  rejectionReason?: string | null;
};

type ExecutionDetailsProps = { run: Run; onClose: () => void };

type NodeDefinition = { id: string; title: Record<'en' | 'es' | 'fr', string>; description: Record<'en' | 'es' | 'fr', string> };

const PIPELINE_NODES: NodeDefinition[] = [
  { id: 'extract-cash', title: { en: 'Extract cash', es: 'Extraer datos de caja', fr: 'Extraire les données de caisse' }, description: { en: 'Read the CSV and extract source records', es: 'Leer el CSV y extraer los registros de origen', fr: 'Lire le CSV et extraire les enregistrements source' } },
  { id: 'validate-cash', title: { en: 'Validate cash', es: 'Validar datos', fr: 'Valider les données' }, description: { en: 'Check required fields, amounts and currencies', es: 'Comprobar campos obligatorios, importes y monedas', fr: 'Vérifier les champs obligatoires, les montants et les devises' } },
  { id: 'prepare-front-cash', title: { en: 'Prepare front cash', es: 'Preparar datos para back office', fr: 'Préparer les données pour le back-office' }, description: { en: 'Normalize and map records for the back office', es: 'Normalizar y adaptar los registros para back office', fr: 'Normaliser et mapper les données pour le back-office' } },
  { id: 'persist-cash', title: { en: 'Persist cash', es: 'Guardar datos', fr: 'Enregistrer les données' }, description: { en: 'Persist validated records in PostgreSQL', es: 'Guardar los registros validados en PostgreSQL', fr: 'Enregistrer les données validées dans PostgreSQL' } },
  { id: 'publish-front-cash', title: { en: 'Publish front cash', es: 'Publicar resultado', fr: 'Publier le résultat' }, description: { en: 'Generate and publish the output file', es: 'Generar y publicar el archivo de salida', fr: 'Générer et publier le fichier de sortie' } },
];

const copy = {
  en: {
    file: 'SOURCE FILE', failedAt: 'FAILED STEP', requested: 'REQUESTED', started: 'STARTED', finished: 'FINISHED',
    reason: 'WHAT WENT WRONG?', flow: 'Pipeline flow', loading: 'Loading execution steps…', loadError: 'Could not load execution steps.',
    noSteps: 'No step information is available yet.', unavailable: 'Not available', technical: 'Technical message (original)',
    skipReason: 'WHY WAS THIS SKIPPED?', skippedFallback: 'This stage was not executed because an earlier stage did not complete.', rejectedNodeDescription: 'Rejected rows and their validation reasons are retained in CashRejected.',
    selectedNode: 'Selected node', nodeDetails: 'Node details', stepId: 'Step ID', startTime: 'Start time', endTime: 'End time',
    succeeded: 'Completed', partialSuccess: 'Partial success', failed: 'Failed', running: 'Running', skipped: 'Skipped', pending: 'Waiting', queued: 'Queued',
    recordsRead: 'Records read', validRecords: 'Valid records', rejectedRecords: 'Rejected records', validPercent: 'Valid', rejectedPercent: 'Rejected',
    validBranch: 'VALID BRANCH', rejectedBranch: 'REJECTED BRANCH', validRoute: 'Continue through prepare, persist and publish', rejectedRoute: 'Saved in CashRejected with row number and rejection reason',
    reviewRejectedRows: 'Review rejected rows', rowNumber: 'Row', account: 'Account', adjustment: 'Adjustment', rejectionReason: 'Rejection reason', rawRow: 'Original row data',
    genericError: 'The execution could not be completed.', unknown: 'The backend returned an error that has no translated description yet.',
    validationFailed: 'Cash validation failed', invalidRecords: 'invalid record(s)', unsupportedCurrency: 'Unsupported currency',
    invalidAmount: 'Invalid amount', missingField: 'Missing required field', invalidRecord: 'Invalid record',
    stepFailure: 'This step failed. Review the error details below.',
  },
  es: {
    file: 'ARCHIVO DE ORIGEN', failedAt: 'PASO FALLIDO', requested: 'SOLICITADA', started: 'INICIO', finished: 'FINALIZACIÓN',
    reason: '¿QUÉ HA FALLADO?', flow: 'Flujo del pipeline', loading: 'Cargando pasos de ejecución…', loadError: 'No se pudieron cargar los pasos.',
    noSteps: 'Todavía no hay información de pasos.', unavailable: 'No disponible', technical: 'Mensaje técnico (original)',
    skipReason: '¿POR QUÉ SE OMITIÓ?', skippedFallback: 'Esta etapa no se ejecutó porque una etapa anterior no pudo completarse.', rejectedNodeDescription: 'Las filas rechazadas y sus motivos de validación se conservan en CashRejected.',
    selectedNode: 'Nodo seleccionado', nodeDetails: 'Detalles del nodo', stepId: 'ID del paso', startTime: 'Hora de inicio', endTime: 'Hora de finalización',
    succeeded: 'Completado', partialSuccess: 'Éxito parcial', failed: 'Fallido', running: 'En ejecución', skipped: 'Omitido', pending: 'En espera', queued: 'En cola',
    recordsRead: 'Registros leídos', validRecords: 'Registros válidos', rejectedRecords: 'Registros rechazados', validPercent: 'Buenos', rejectedPercent: 'Malos',
    validBranch: 'RAMA VÁLIDA', rejectedBranch: 'RAMA DE RECHAZOS', validRoute: 'Continúan por preparación, persistencia y publicación', rejectedRoute: 'Guardados en CashRejected con número de fila y motivo del rechazo',
    reviewRejectedRows: 'Ver registros rechazados', rowNumber: 'Fila', account: 'Cuenta', adjustment: 'Ajuste', rejectionReason: 'Motivo del rechazo', rawRow: 'Datos originales de la fila',
    genericError: 'No se pudo completar la ejecución.', unknown: 'El backend devolvió un error cuya descripción todavía no está traducida.',
    validationFailed: 'La validación de caja ha fallado', invalidRecords: 'registro(s) no válido(s)', unsupportedCurrency: 'Moneda no admitida',
    invalidAmount: 'Importe no válido', missingField: 'Falta un campo obligatorio', invalidRecord: 'Registro no válido',
    stepFailure: 'Este paso ha fallado. Revisa los detalles del error.',
  },
  fr: {
    file: 'FICHIER SOURCE', failedAt: 'ÉTAPE EN ÉCHEC', requested: 'DEMANDÉE', started: 'DÉBUT', finished: 'FIN',
    reason: 'QUE S’EST-IL PASSÉ ?', flow: 'Flux du pipeline', loading: 'Chargement des étapes…', loadError: 'Impossible de charger les étapes.',
    noSteps: 'Aucune information sur les étapes pour le moment.', unavailable: 'Indisponible', technical: 'Message technique (original)',
    skipReason: 'POURQUOI CETTE ÉTAPE A-T-ELLE ÉTÉ IGNORÉE ?', skippedFallback: 'Cette étape n’a pas été exécutée car une étape précédente n’a pas abouti.', rejectedNodeDescription: 'Les lignes rejetées et leurs motifs de validation sont conservés dans CashRejected.',
    selectedNode: 'Nœud sélectionné', nodeDetails: 'Détails du nœud', stepId: 'ID de l’étape', startTime: 'Heure de début', endTime: 'Heure de fin',
    succeeded: 'Terminé', partialSuccess: 'Succès partiel', failed: 'Échec', running: 'En cours', skipped: 'Ignoré', pending: 'En attente', queued: 'En file',
    recordsRead: 'Enregistrements lus', validRecords: 'Enregistrements valides', rejectedRecords: 'Enregistrements rejetés', validPercent: 'Valides', rejectedPercent: 'Rejetés',
    validBranch: 'BRANCHE VALIDE', rejectedBranch: 'BRANCHE DES REJETS', validRoute: 'Continuent vers la préparation, la persistance et la publication', rejectedRoute: 'Enregistrés dans CashRejected avec le numéro de ligne et le motif du rejet',
    reviewRejectedRows: 'Voir les lignes rejetées', rowNumber: 'Ligne', account: 'Compte', adjustment: 'Ajustement', rejectionReason: 'Motif du rejet', rawRow: 'Données originales de la ligne',
    genericError: 'L’exécution n’a pas pu aboutir.', unknown: 'Le backend a renvoyé une erreur dont la description n’est pas encore traduite.',
    validationFailed: 'Échec de la validation des données de caisse', invalidRecords: 'enregistrement(s) invalide(s)', unsupportedCurrency: 'Devise non prise en charge',
    invalidAmount: 'Montant invalide', missingField: 'Champ obligatoire manquant', invalidRecord: 'Enregistrement invalide',
    stepFailure: 'Cette étape a échoué. Consultez les détails de l’erreur ci-dessous.',
  },
};

function formatStepDate(value: string | number | null | undefined): string {
  if (value === null || value === undefined || value === '') return '';
  const isNumeric = typeof value === 'number' || /^\d+(\.\d+)?$/.test(String(value));
  const raw = Number(value);
  const date = new Date(isNumeric ? raw * (Math.abs(raw) < 1e12 ? 1000 : 1) : String(value));
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString();
}

function translateError(message: string, language: 'en' | 'es' | 'fr'): string {
  if (language === 'en') return message;
  const words = copy[language];
  let translated = message;
  translated = translated.replace(/Cash validation failed/gi, words.validationFailed);
  translated = translated.replace(/(\d+) invalid record\(s\)/gi, `$1 ${words.invalidRecords}`);
  translated = translated.replace(/Unsupported currency/gi, words.unsupportedCurrency);
  translated = translated.replace(/Invalid amount/gi, words.invalidAmount);
  translated = translated.replace(/Missing required field/gi, words.missingField);
  translated = translated.replace(/Missing accountCode/gi, language === 'es' ? 'Falta accountCode' : 'accountCode manquant');
  translated = translated.replace(/Missing adjustmentId/gi, language === 'es' ? 'Falta adjustmentId' : 'adjustmentId manquant');
  translated = translated.replace(/Missing currency/gi, language === 'es' ? 'Falta currency' : 'Devise manquante');
  translated = translated.replace(/Missing amount/gi, language === 'es' ? 'Falta amount' : 'Montant manquant');
  translated = translated.replace(/Amount must be zero or positive/gi, language === 'es' ? 'El importe debe ser cero o positivo' : 'Le montant doit être nul ou positif');
  translated = translated.replace(/Invalid record/gi, words.invalidRecord);
  translated = translated.replace(/Cash validation rejected all (\d+) record\(s\); no valid records were available to publish/gi,
    language === 'es' ? 'Se rechazaron los $1 registros: no había registros válidos para publicar'
      : 'Tous les $1 enregistrements ont été rejetés : aucun enregistrement valide à publier');
  translated = translated.replace(/No se pudo subir el CSV\./gi, language === 'fr' ? 'Impossible de téléverser le fichier CSV.' : 'No se pudo subir el CSV.');
  if (translated === message) return words.unknown;
  return translated;
}

function statusLabel(status: string, language: 'en' | 'es' | 'fr') {
  const words = copy[language];
  switch (status.toUpperCase()) {
    case 'SUCCEEDED': case 'SUCCESS': case 'COMPLETED': return words.succeeded;
    case 'PARTIAL_SUCCESS': return words.partialSuccess;
    case 'FAILED': return words.failed;
    case 'RUNNING': return words.running;
    case 'SKIPPED': return words.skipped;
    case 'QUEUED': case 'PENDING': return words.queued;
    default: return words.pending;
  }
}

export function ExecutionDetails({ run, onClose }: ExecutionDetailsProps) {
  const { t, language } = useApp();
  const { authorization } = useAuth();
  const words = copy[language];
  const [steps, setSteps] = useState<PersistedStep[]>([]);
  const [stepsState, setStepsState] = useState<'loading' | 'loaded' | 'error'>('loading');
  const [rejectedRows, setRejectedRows] = useState<RejectedCashRow[]>([]);
  const [rejectedRowsState, setRejectedRowsState] = useState<'loading' | 'loaded' | 'error'>('loaded');
  const [acceptedRows, setAcceptedRows] = useState<PersistedCashRow[]>([]);
  const [cashRowsState, setCashRowsState] = useState<'loading' | 'loaded' | 'error'>('loaded');
  const [selectedNodeId, setSelectedNodeId] = useState(run.failedStepId || 'extract-cash');

  useEffect(() => {
    const controller = new AbortController();
    setStepsState('loading');
    setSelectedNodeId(run.failedStepId || 'extract-cash');
    if ((run.totalRecords ?? 0) > 0) {
      setCashRowsState('loading');
      fetch(`${API_BASE}/api/executions/${encodeURIComponent(run.id)}/cash-records`, { signal: controller.signal, headers: authorization ? { Authorization: authorization } : {} })
        .then(response => {
          if (!response.ok) throw new Error(`API responded ${response.status}`);
          return response.json();
        })
        .then(payload => {
          const records = Array.isArray(payload.records) ? payload.records as PersistedCashRow[] : [];
          setAcceptedRows(records.filter(record => record.processingStatus === 'ACCEPTED'));
          setCashRowsState('loaded');
        })
        .catch(error => {
          if (!(error instanceof Error) || error.name !== 'AbortError') setCashRowsState('error');
        });
    } else {
      setAcceptedRows([]);
      setCashRowsState('loaded');
    }
    if ((run.rejectedRecords ?? 0) > 0) {
      setRejectedRowsState('loading');
      fetch(`${API_BASE}/api/executions/${encodeURIComponent(run.id)}/rejected-records`, { signal: controller.signal, headers: authorization ? { Authorization: authorization } : {} })
        .then(response => {
          if (!response.ok) throw new Error(`API responded ${response.status}`);
          return response.json();
        })
        .then(payload => {
          setRejectedRows(Array.isArray(payload.records) ? payload.records : []);
          setRejectedRowsState('loaded');
        })
        .catch(error => {
          if (!(error instanceof Error) || error.name !== 'AbortError') setRejectedRowsState('error');
        });
    } else {
      setRejectedRows([]);
      setRejectedRowsState('loaded');
    }

    fetch(`${API_BASE}/api/executions/${encodeURIComponent(run.id)}/steps`, { signal: controller.signal, headers: authorization ? { Authorization: authorization } : {} })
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
  }, [authorization, run.id, run.failedStepId, run.rejectedRecords, run.totalRecords]);

  const nodeStates = useMemo(() => PIPELINE_NODES.map((node, index) => {
    const persisted = steps.find(step => step.stepId === node.id);
    const allRowsRejected = run.status === 'Failed'
      && run.failedStepId === node.id
      && run.validRecords === 0
      && (run.rejectedRecords ?? 0) > 0;
    if (persisted) return { node, status: allRowsRejected ? 'FAILED' : persisted.status.toUpperCase(), persisted };
    const failedIndex = PIPELINE_NODES.findIndex(item => item.id === run.failedStepId);
    if (run.status === 'Failed' && failedIndex >= 0 && index > failedIndex) return { node, status: 'SKIPPED', persisted: undefined };
    return { node, status: 'PENDING', persisted: undefined };
  }), [steps, run.failedStepId, run.status]);

  const selected = nodeStates.find(item => item.node.id === selectedNodeId) ?? nodeStates[0];
  const rawError = selected?.persisted?.errorMessage || run.errorMessage || '';
  const translatedError = rawError ? translateError(rawError, language) : '';
  const skippedReason = selected?.persisted?.skipReason || '';
  const translatedSkipReason = skippedReason
    ? (translateError(skippedReason, language) === words.unknown ? skippedReason : translateError(skippedReason, language))
    : words.skippedFallback;
  const validCount = run.validRecords ?? 0;
  const rejectedCount = run.rejectedRecords ?? 0;
  const hasRecordMetrics = run.totalRecords !== undefined
    && ['Succeeded', 'PartialSuccess', 'Failed'].includes(run.status);
  const totalCount = run.totalRecords ?? 0;
  const validPercent = totalCount > 0 ? (validCount / totalCount) * 100 : 0;
  const rejectedPercent = totalCount > 0 ? (rejectedCount / totalCount) * 100 : 0;
  const formatPercent = (value: number) => `${Math.round(value * 10) / 10}%`;

  const dateLabel = (value: string | null) => value || words.unavailable;

  return <div className="execution-flow-backdrop" onClick={onClose}>
    <section className="execution-flow-modal" role="dialog" aria-modal="true" aria-label={t('executionDetail')} onClick={event => event.stopPropagation()}>
      <header className="execution-flow-header">
        <div><div className="eyebrow">{t('executionDetail')}</div><h2>{run.pipeline}</h2><p className="execution-flow-id">{run.id}</p></div>
        <div className="execution-flow-header-actions"><Status status={run.status}/><button className="close-detail" onClick={onClose} aria-label={t('close')}><X size={17}/></button></div>
      </header>
      <div className="execution-flow-meta">
        <div><small>{words.file}</small><b><FileText size={14}/>{run.sourceFile || '—'}</b></div>
        <div><small>{words.requested}</small><b>{run.requestedAt}</b></div>
        <div><small>{words.started}</small><b>{dateLabel(run.startedAt)}</b></div>
        <div><small>{words.finished}</small><b>{dateLabel(run.finishedAt)}</b></div>
      </div>
      <div className="execution-flow-content">
        <section className="flow-canvas">
          <div className="flow-section-title"><div><h3>{words.flow}</h3><p>{language === 'es' ? 'Recorrido real de los datos por cada etapa' : language === 'fr' ? 'Parcours réel des données à travers chaque étape' : 'Actual data path through each processing stage'}</p></div><span className="flow-node-count">{steps.length}/{PIPELINE_NODES.length}</span></div>
          {hasRecordMetrics && <div className="flow-record-summary">
            <div><small>{words.recordsRead}</small><b>{totalCount}</b></div>
            <div className="valid"><small>{words.validRecords}</small><b>{validCount}</b><em>{words.validPercent}: {formatPercent(validPercent)}</em></div>
            <div className="rejected"><small>{words.rejectedRecords}</small><b>{rejectedCount}</b><em>{words.rejectedPercent}: {formatPercent(rejectedPercent)}</em></div>
            <div className="flow-record-bar" role="img" aria-label={`${formatPercent(validPercent)} valid, ${formatPercent(rejectedPercent)} rejected`}><span className="good-fill" style={{ width: `${validPercent}%` }}/><span className="bad-fill" style={{ width: `${rejectedPercent}%` }}/></div>
          </div>}
          <button className={`flow-source-node ${run.status === 'Failed' ? 'has-error' : ''}`} onClick={() => setSelectedNodeId('extract-cash')}>
            <span className="flow-node-icon"><FileText size={18}/></span><span><b>{run.sourceFile || (language === 'es' ? 'Archivo CSV' : language === 'fr' ? 'Fichier CSV' : 'CSV file')}</b><small>{language === 'es' ? 'Entrada de datos' : language === 'fr' ? 'Entrée des données' : 'Data input'}</small></span>
          </button>
          {nodeStates.map((item, index) => {
            const failed = item.status === 'FAILED';
            const succeeded = ['SUCCEEDED', 'SUCCESS', 'COMPLETED'].includes(item.status);
            const running = item.status === 'RUNNING';
            const skipped = item.status === 'SKIPPED';
            const stateClass = failed ? 'failed' : succeeded ? 'succeeded' : running ? 'running' : skipped ? 'skipped' : 'pending';
            const Icon = failed ? AlertCircle : succeeded ? CheckCircle2 : running ? LoaderCircle : Clock3;
            const StageIcon = [FileSearch, ShieldCheck, SlidersHorizontal, Database, Send][index];
            return <div className="flow-node-wrap" key={item.node.id}>
              <div className={`flow-connector ${succeeded || failed || skipped ? stateClass : ''}`}><span/></div>
              <button className={`flow-node ${stateClass} ${selectedNodeId === item.node.id ? 'selected' : ''}`} onClick={() => setSelectedNodeId(item.node.id)} aria-pressed={selectedNodeId === item.node.id}>
                <span className="flow-node-icon-wrap"><StageIcon size={23}/></span>
                <span className="flow-node-main">
                  <span className="flow-node-kicker">{language === 'es' ? `ETAPA ${String(index + 1).padStart(2, '0')}` : language === 'fr' ? `ÉTAPE ${String(index + 1).padStart(2, '0')}` : `STAGE ${String(index + 1).padStart(2, '0')}`}</span>
                  <b>{item.node.title[language]}</b>
                  <small>{item.node.description[language]}</small>
                </span>
                <span className="flow-node-status"><Icon size={15}/>{statusLabel(item.status, language)}</span>
              </button>
              {item.node.id === 'validate-cash' && hasRecordMetrics && (validCount > 0 || rejectedCount > 0) && <div className={`flow-branch-grid ${validCount > 0 ? 'has-valid-route' : 'rejected-only'}`}>
                {validCount > 0 && <div className="flow-branch-card valid">
                  <b>{words.validBranch}</b><strong>{validCount}</strong><small>{words.validRoute}</small>
                  <details className="flow-rejected-details">
                    <summary>{language === 'es' ? 'Ver registros válidos' : language === 'fr' ? 'Voir les lignes valides' : 'Review accepted rows'}</summary>
                    {cashRowsState === 'loading' && <small>{words.loading}</small>}
                    {cashRowsState === 'error' && <small>{words.loadError}</small>}
                    {acceptedRows.map(record => <div className="flow-rejected-row" key={record.sourceRowNumber}>
                      <b>{words.rowNumber} {record.sourceRowNumber}</b>
                      <span>{words.account}: {record.accountCode || '—'}</span>
                      <span>{words.adjustment}: {record.adjustmentId || '—'}</span>
                      <span>{record.currency || '—'} · {record.amount || '—'}</span>
                      {record.rawRecord && <details><summary>{words.rawRow}</summary><code>{record.rawRecord}</code></details>}
                    </div>)}
                    {cashRowsState === 'loaded' && acceptedRows.length === 0 && <small>{language === 'es' ? 'No hay registros aceptados guardados.' : language === 'fr' ? 'Aucune ligne acceptée enregistrée.' : 'No accepted rows were persisted.'}</small>}
                  </details>
                </div>}
                {rejectedCount > 0 && <div className="flow-branch-card rejected">
                  <div className="flow-rejected-node"><AlertCircle size={19}/><span><b>CashRejected</b><small>{words.rejectedNodeDescription}</small></span></div>
                  <b>{words.rejectedBranch}</b><strong>{rejectedCount}</strong><small>{words.rejectedRoute}</small>
                  <details className="flow-rejected-details">
                    <summary>{words.reviewRejectedRows}</summary>
                    {rejectedRowsState === 'loading' && <small>{words.loading}</small>}
                    {rejectedRowsState === 'error' && <small>{words.loadError}</small>}
                    {rejectedRows.map(record => <div className="flow-rejected-row" key={record.sourceRowNumber}>
                      <b>{words.rowNumber} {record.sourceRowNumber}</b>
                      <span>{words.account}: {record.accountCode || '—'}</span>
                      <span>{words.adjustment}: {record.adjustmentId || '—'}</span>
                      <span>{record.currency || '—'} · {record.amount || '—'}</span>
                      <strong>{translateError(record.rejectionReason, language)}</strong>
                      {record.rawRecord && <details><summary>{words.rawRow}</summary><code>{record.rawRecord}</code></details>}
                    </div>)}
                  </details>
                </div>}
              </div>}
            </div>;
          })}
          <div className="flow-connector flow-end-connector"><span/></div>
          <div className={`flow-output-node ${run.status === 'Succeeded' || run.status === 'PartialSuccess' ? 'succeeded' : run.status === 'Failed' ? 'failed' : ''}`}>
            <CheckCircle2 size={17}/><span><b>{language === 'es' ? 'Salida del pipeline' : language === 'fr' ? 'Sortie du pipeline' : 'Pipeline output'}</b><small>{run.status === 'PartialSuccess' ? words.partialSuccess : run.status === 'Succeeded' ? (language === 'es' ? 'Resultado publicado' : language === 'fr' ? 'Résultat publié' : 'Output published') : run.status === 'Failed' ? (language === 'es' ? 'No se completó la publicación' : language === 'fr' ? 'Publication non terminée' : 'Publishing not completed') : words.pending}</small></span>
          </div>
        </section>
        <aside className="flow-inspector">
          <div className="flow-inspector-heading"><span>{words.selectedNode}</span><h3>{selected.node.title[language]}</h3><p>{selected.node.description[language]}</p></div>
          <div className="flow-inspector-row"><small>{words.stepId}</small><b>{selected.node.id}</b></div>
          <div className="flow-inspector-row"><small>{t('status')}</small><b>{statusLabel(selected.status, language)}</b></div>
          <div className="flow-inspector-row"><small>{words.startTime}</small><b>{formatStepDate(selected.persisted?.startedAt) || words.unavailable}</b></div>
          <div className="flow-inspector-row"><small>{words.endTime}</small><b>{formatStepDate(selected.persisted?.finishedAt) || words.unavailable}</b></div>
          {stepsState === 'loading' && <p className="flow-inspector-note">{words.loading}</p>}
          {stepsState === 'error' && <p className="flow-inspector-note error">{words.loadError}</p>}
          {stepsState === 'loaded' && steps.length === 0 && <p className="flow-inspector-note">{words.noSteps}</p>}
          {selected.status === 'FAILED' && <div className="flow-error-card"><b>{words.reason}</b><p>{translatedError || words.stepFailure}</p>{rawError && <details><summary>{words.technical}</summary><code>{rawError}</code></details>}</div>}
          {selected.status === 'SKIPPED' && <div className="flow-skip-card"><b>{words.skipReason}</b><p>{translatedSkipReason}</p></div>}
          {run.failedStepId && <div className="flow-failure-marker"><AlertCircle size={15}/><span>{words.failedAt}: <b>{run.failedStepId}</b></span></div>}
        </aside>
      </div>
    </section>
  </div>;
}
