import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useApp } from '../app/AppProvider';
import { pick } from '../app/i18n';
import { executionsApi } from '../api/endpoints';
import type { CashRecord } from '../api/types';
import { useApiResource } from '../hooks/useApiResource';
import { translateReason } from '../features/executions/ExecutionDetails';
import { Loading, LoadError, PageHeader } from './PageStates';

const copy = {
  en: { eyebrow: 'RESULTS AND ERRORS', title: 'Execution results', back: 'Back to execution', accepted: 'Accepted', rejected: 'Rejected', row: 'Row', account: 'Account', adjustment: 'Adjustment', currency: 'Currency', amount: 'Amount', reason: 'Rejection reason', raw: 'Original row', noAccepted: 'No accepted records were kept for this execution.', noRejected: 'No records were rejected.', file: 'Source file', download: 'Download rejected rows (CSV)' },
  es: { eyebrow: 'RESULTADOS Y ERRORES', title: 'Resultados de la ejecución', back: 'Volver a la ejecución', accepted: 'Aceptados', rejected: 'Rechazados', row: 'Fila', account: 'Cuenta', adjustment: 'Ajuste', currency: 'Moneda', amount: 'Importe', reason: 'Motivo del rechazo', raw: 'Fila original', noAccepted: 'No se guardaron registros aceptados para esta ejecución.', noRejected: 'No se rechazó ningún registro.', file: 'Archivo de origen', download: 'Descargar rechazados (CSV)' },
  fr: { eyebrow: 'RÉSULTATS ET ERREURS', title: 'Résultats de l’exécution', back: 'Retour à l’exécution', accepted: 'Acceptés', rejected: 'Rejetés', row: 'Ligne', account: 'Compte', adjustment: 'Ajustement', currency: 'Devise', amount: 'Montant', reason: 'Motif du rejet', raw: 'Ligne d’origine', noAccepted: 'Aucun enregistrement accepté n’a été conservé.', noRejected: 'Aucun enregistrement rejeté.', file: 'Fichier source', download: 'Télécharger les rejets (CSV)' },
};

type Kind = 'accepted' | 'rejected';

/** Quotes a CSV field when needed (RFC 4180). */
function csvField(value: string | number | null): string {
  const text = value === null ? '' : String(value);
  return /[",\n\r]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
}

export function rejectedRowsCsv(records: CashRecord[]): string {
  const header = ['sourceRowNumber', 'accountCode', 'adjustmentId', 'currency', 'amount', 'rejectionReason', 'rawRecord'];
  const lines = records.map(record => [record.sourceRowNumber, record.accountCode, record.adjustmentId,
    record.currency, record.amount, record.rejectionReason, record.rawRecord].map(csvField).join(','));
  return [header.join(','), ...lines].join('\n') + '\n';
}

export function ExecutionResultsPage() {
  const { id = '' } = useParams();
  const { language } = useApp();
  const words = pick(language, copy);
  const [kind, setKind] = useState<Kind>('rejected');
  const accepted = useApiResource(`accepted:${id}`, signal => executionsApi.records(id, 'accepted', { signal }));
  const rejected = useApiResource(`rejected:${id}`, signal => executionsApi.records(id, 'rejected', { signal }));

  const acceptedRows = (accepted.data?.records ?? []).filter(record => record.processingStatus === 'ACCEPTED');
  const rejectedRows = rejected.data?.records ?? [];
  const current = kind === 'accepted' ? accepted : rejected;
  const rows = kind === 'accepted' ? acceptedRows : rejectedRows;
  const sourceFile = accepted.data?.sourceFile ?? rejected.data?.sourceFile;

  const download = () => {
    const url = URL.createObjectURL(new Blob([rejectedRowsCsv(rejectedRows)], { type: 'text/csv' }));
    const anchor = document.createElement('a');
    anchor.href = url;
    anchor.download = `rejected-${sourceFile ?? id}`.replace(/\.csv$/i, '') + '.csv';
    anchor.click();
    URL.revokeObjectURL(url);
  };

  return <>
    <PageHeader eyebrow={words.eyebrow} title={words.title}
      intro={sourceFile ? `${words.file}: ${sourceFile}` : id}
      actions={<Link className="secondary" to={`/executions/${id}`}>{words.back}</Link>}/>
    <section className="panel runs-panel results-panel">
      <div className="run-toolbar">
        <div className="tabs" role="group">
          <button className={kind === 'rejected' ? 'chosen' : ''} aria-pressed={kind === 'rejected'} onClick={() => setKind('rejected')}>
            {words.rejected} ({rejected.data ? rejectedRows.length : '…'})</button>
          <button className={kind === 'accepted' ? 'chosen' : ''} aria-pressed={kind === 'accepted'} onClick={() => setKind('accepted')}>
            {words.accepted} ({accepted.data ? acceptedRows.length : '…'})</button>
        </div>
        {kind === 'rejected' && rejectedRows.length > 0 &&
          <button className="secondary" onClick={download}>{words.download}</button>}
      </div>
      {current.loading ? <Loading/> : current.error ? <LoadError error={current.error} onRetry={current.reload}/> :
        rows.length === 0 ? <div className="empty">{kind === 'accepted' ? words.noAccepted : words.noRejected}</div> :
          <div className="table-wrap"><table><thead><tr>
            <th className="num">{words.row}</th><th>{words.account}</th><th>{words.adjustment}</th><th>{words.currency}</th><th className="num">{words.amount}</th>
            {kind === 'rejected' && <th>{words.reason}</th>}<th>{words.raw}</th>
          </tr></thead><tbody>{rows.map(record => <tr key={record.sourceRowNumber}>
            <td className="num">{record.sourceRowNumber}</td><td>{record.accountCode || '—'}</td><td>{record.adjustmentId || '—'}</td>
            <td>{record.currency || '—'}</td><td className="num">{record.amount || '—'}</td>
            {kind === 'rejected' && <td className="reason-cell" title={record.rejectionReason ?? ''}>{record.rejectionReason ? translateReason(record.rejectionReason, language) : '—'}</td>}
            <td><code className="raw-row">{record.rawRecord || '—'}</code></td>
          </tr>)}</tbody></table></div>}
    </section>
  </>;
}
