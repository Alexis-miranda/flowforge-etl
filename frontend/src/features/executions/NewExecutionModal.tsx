import { useEffect, useState } from 'react';
import { FileUp, Workflow, X } from 'lucide-react';
import { useApp } from '../../app/AppProvider';

export type SourceOption = { sourceCode: string; displayName: string; countryCode: string; enabled: boolean };
export type NewExecutionInput = { file: File; sourceCode: string };
type NewExecutionModalProps = { open: boolean; notice: string; sources: SourceOption[]; onClose: () => void; onCreate: (input: NewExecutionInput) => Promise<void> };

const modalCopy = {
  en: {
    title: 'New Cash execution', subtitle: 'Select a source and upload a CSV file.', source: 'Back Office source', chooseSource: 'Select a source', noSources: 'No enabled CASH sources are registered.', file: 'CSV file',
    max: 'Maximum 25 MiB. The file is stored on the server and queued for the Cash worker.',
    choose: 'Choose a CSV file.', onlyCsv: 'Only .csv files are supported.', empty: 'The file is empty.',
    tooLarge: 'The maximum file size is 25 MiB.', uploadError: 'Could not upload the file.',
    cancel: 'Cancel', sending: 'Uploading…', submit: 'Upload and run',
  },
  es: {
    title: 'Nueva ejecución Cash', subtitle: 'Selecciona el origen y sube un archivo CSV.', source: 'Origen Back Office', chooseSource: 'Selecciona un origen', noSources: 'No hay fuentes CASH activas registradas.', file: 'Archivo CSV',
    max: 'Máximo 25 MiB. El archivo se guarda en el servidor y se encola para el worker Cash.',
    choose: 'Selecciona un archivo CSV.', onlyCsv: 'Solo se admiten archivos .csv.', empty: 'El archivo está vacío.',
    tooLarge: 'El tamaño máximo es 25 MiB.', uploadError: 'No se pudo subir el archivo.',
    cancel: 'Cancelar', sending: 'Subiendo…', submit: 'Subir y ejecutar',
  },
  fr: {
    title: 'Nouvelle exécution Cash', subtitle: 'Sélectionnez une source et téléversez un fichier CSV.', source: 'Source Back Office', chooseSource: 'Sélectionnez une source', noSources: 'Aucune source CASH active n’est enregistrée.', file: 'Fichier CSV',
    max: 'Maximum 25 Mio. Le fichier est enregistré sur le serveur et mis en file pour le worker Cash.',
    choose: 'Sélectionnez un fichier CSV.', onlyCsv: 'Seuls les fichiers .csv sont acceptés.', empty: 'Le fichier est vide.',
    tooLarge: 'La taille maximale est de 25 Mio.', uploadError: 'Impossible de téléverser le fichier.',
    cancel: 'Annuler', sending: 'Téléversement…', submit: 'Téléverser et exécuter',
  },
};

function translateUploadError(message: string, language: 'en' | 'es' | 'fr') {
  if (language === 'en') return message;
  const words = modalCopy[language];
  const normalized = message.toLowerCase();
  if (normalized.includes('only') && normalized.includes('csv')) return words.onlyCsv;
  if (normalized.includes('empty')) return words.empty;
  if (normalized.includes('25 mib') || normalized.includes('25 mb') || normalized.includes('size limit')) return words.tooLarge;
  if (normalized.includes('upload') || normalized.includes('subir')) return words.uploadError;
  return message;
}

export function NewExecutionModal({ open, notice, sources, onClose, onCreate }: NewExecutionModalProps) {
  const { t, language } = useApp();
  const words = modalCopy[language];
  const [file, setFile] = useState<File | null>(null);
  const [sourceCode, setSourceCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [validationMessage, setValidationMessage] = useState('');
  useEffect(() => {
    if (!sources.some(source => source.sourceCode === sourceCode)) {
      setSourceCode(sources[0]?.sourceCode ?? '');
    }
  }, [sources, sourceCode]);
  if (!open) return null;
  const handleSubmit = async () => {
    if (!sourceCode) { setValidationMessage(words.noSources); return; }
    if (!file) { setValidationMessage(words.choose); return; }
    if (!file.name.toLowerCase().endsWith('.csv')) { setValidationMessage(words.onlyCsv); return; }
    if (file.size === 0) { setValidationMessage(words.empty); return; }
    if (file.size > 25 * 1024 * 1024) { setValidationMessage(words.tooLarge); return; }
    setValidationMessage('');
    setBusy(true);
    try { await onCreate({ file, sourceCode }); setFile(null); }
    catch (error) { setValidationMessage(translateUploadError(error instanceof Error ? error.message : words.uploadError, language)); }
    finally { setBusy(false); }
  };
  return <div className="modal-backdrop" onClick={busy ? undefined : onClose}>
    <div className="modal" role="dialog" aria-modal="true" aria-labelledby="new-execution-title" onClick={event => event.stopPropagation()}>
      <div className="modal-head"><div><h2 id="new-execution-title">{words.title}</h2><p>{words.subtitle}</p></div>
        <button className="icon-btn" onClick={onClose} aria-label={t('close')} disabled={busy}><X size={17}/></button></div>
      <div className="field-label">{t('pipeline')}</div><div className="pipeline-select"><Workflow size={16}/>{t('cashReconciliation')}<span>API</span></div>
      <label htmlFor="execution-source">{words.source}</label>
      <select id="execution-source" className="form-input" value={sourceCode} onChange={event => setSourceCode(event.target.value)} disabled={busy || sources.length === 0}>
        <option value="">{words.chooseSource}</option>
        {sources.map(source => <option key={source.sourceCode} value={source.sourceCode}>{source.displayName} ({source.countryCode} · {source.sourceCode})</option>)}
      </select>
      {sources.length === 0 && <p className="modal-note">{words.noSources}</p>}
      <label htmlFor="execution-file">{words.file}</label>
      <input id="execution-file" className="form-input" type="file" accept=".csv,text/csv" onChange={e => setFile(e.target.files?.[0] ?? null)} disabled={busy}/>
      {file && <p className="modal-note">{file.name} · {(file.size / 1024).toFixed(1)} KB</p>}
      <p className="modal-note">{words.max}</p>
      {validationMessage && <div className="notice" role="alert">{validationMessage}</div>}
      {notice && <div className="notice">{notice}</div>}
      <div className="modal-actions"><button className="secondary" onClick={onClose} disabled={busy}>{words.cancel}</button><button className="primary" onClick={handleSubmit} disabled={busy || sources.length === 0}><FileUp size={15}/>{busy ? words.sending : words.submit}</button></div>
    </div>
  </div>;
}
