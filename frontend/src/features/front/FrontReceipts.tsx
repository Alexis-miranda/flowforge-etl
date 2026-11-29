import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { CheckCircle2, Download, Eye, FileCheck2, RefreshCw, Search, Send, XCircle } from 'lucide-react';
import type { Language } from '../../app/AppProvider';

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? 'http://127.0.0.1:8080';

type Receipt = {
  acknowledgementId: string;
  sourceFile: string;
  backOfficeCode: string;
  outputFileName: string;
  payloadSha256: string;
  status: 'ACCEPTED' | 'REJECTED' | string;
  recordCount: number;
  acceptedCount: number;
  rejectedCount: number;
  rejectionReason: string | null;
  receivedAt: string;
};

type Props = { authorization: string; language: Language; canReceive: boolean };

const copy = {
  es: {
    eyebrow: 'ENTREGA FINANCIERA', title: 'Recepciones FRONT',
    intro: 'Consulta los archivos publicados y los acuses del receptor FRONT simulado.',
    refresh: 'Actualizar', receiveTitle: 'Registrar recepción simulada',
    receiveHelp: 'Introduce el nombre del archivo de origen que ya tenga una entrega PUBLISHED.',
    sourceFile: 'Archivo de origen', receive: 'Enviar al receptor', sending: 'Enviando…',
    history: 'Historial de acuses', empty: 'Todavía no hay recepciones FRONT.',
    loading: 'Cargando recepciones…', file: 'ARCHIVO', backOffice: 'BACK OFFICE',
    records: 'REGISTROS', received: 'RECIBIDO', status: 'ESTADO', ack: 'ACKNOWLEDGEMENT ID',
    hash: 'SHA-256 DEL PAYLOAD', reason: 'Motivo de rechazo', accepted: 'Aceptado',
    rejected: 'Rechazado', error: 'No se pudo completar la operación.',
    success: 'Recepción registrada correctamente.', adminOnly: 'Solo ADMIN puede enviar archivos al receptor.',
    count: 'registros', valid: 'válidos', invalid: 'rechazados', search: 'Buscar archivo o Back Office', all: 'Todos los estados', from: 'Desde', to: 'Hasta', noMatches: 'No hay recepciones que coincidan con los filtros.', detail: 'Ver detalle', hideDetail: 'Ocultar detalle', download: 'Descargar CSV', downloading: 'Descargando…', downloadError: 'No se pudo descargar el CSV.',
  },
  en: {
    eyebrow: 'FINANCIAL DELIVERY', title: 'FRONT receipts',
    intro: 'Review published files and acknowledgements from the simulated FRONT receiver.',
    refresh: 'Refresh', receiveTitle: 'Register simulated receipt',
    receiveHelp: 'Enter the source filename for an output delivery with PUBLISHED status.',
    sourceFile: 'Source file', receive: 'Send to receiver', sending: 'Sending…',
    history: 'Acknowledgement history', empty: 'No FRONT receipts yet.',
    loading: 'Loading receipts…', file: 'FILE', backOffice: 'BACK OFFICE',
    records: 'RECORDS', received: 'RECEIVED', status: 'STATUS', ack: 'ACKNOWLEDGEMENT ID',
    hash: 'PAYLOAD SHA-256', reason: 'Rejection reason', accepted: 'Accepted',
    rejected: 'Rejected', error: 'The operation could not be completed.',
    success: 'Receipt registered successfully.', adminOnly: 'Only ADMIN users can submit files to the receiver.',
    count: 'records', valid: 'accepted', invalid: 'rejected', search: 'Search file or Back Office', all: 'All statuses', from: 'From', to: 'To', noMatches: 'No receipts match these filters.', detail: 'View details', hideDetail: 'Hide details', download: 'Download CSV', downloading: 'Downloading…', downloadError: 'Could not download the CSV.',
  },
  fr: {
    eyebrow: 'LIVRAISON FINANCIÈRE', title: 'Réceptions FRONT',
    intro: 'Consultez les fichiers publiés et les accusés du récepteur FRONT simulé.',
    refresh: 'Actualiser', receiveTitle: 'Enregistrer une réception simulée',
    receiveHelp: 'Saisissez le nom du fichier source dont la livraison est déjà PUBLISHED.',
    sourceFile: 'Fichier source', receive: 'Envoyer au récepteur', sending: 'Envoi…',
    history: 'Historique des accusés', empty: 'Aucune réception FRONT pour le moment.',
    loading: 'Chargement des réceptions…', file: 'FICHIER', backOffice: 'BACK OFFICE',
    records: 'ENREGISTREMENTS', received: 'REÇU', status: 'ÉTAT', ack: 'IDENTIFIANT ACK',
    hash: 'SHA-256 DU PAYLOAD', reason: 'Motif du rejet', accepted: 'Accepté',
    rejected: 'Rejeté', error: 'Impossible de terminer l’opération.',
    success: 'Réception enregistrée.', adminOnly: 'Seuls les ADMIN peuvent envoyer des fichiers au récepteur.',
    count: 'enregistrements', valid: 'acceptés', invalid: 'rejetés', search: 'Rechercher fichier ou Back Office', all: 'Tous les états', from: 'Du', to: 'Au', noMatches: 'Aucune réception ne correspond aux filtres.', detail: 'Voir le détail', hideDetail: 'Masquer le détail', download: 'Télécharger CSV', downloading: 'Téléchargement…', downloadError: 'Impossible de télécharger le CSV.',
  },
} as const;

function dateLabel(value: string, language: Language) {
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString(language === 'es' ? 'es-ES' : language === 'fr' ? 'fr-FR' : 'en-GB');
}

async function responseError(response: Response, fallback: string) {
  try {
    const body = await response.json() as { detail?: string; message?: string; error?: string };
    return body.detail || body.message || body.error || fallback;
  } catch {
    return fallback;
  }
}

export function FrontReceipts({ authorization, language, canReceive }: Props) {
  const t = copy[language];
  const [receipts, setReceipts] = useState<Receipt[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [sourceFile, setSourceFile] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [dateFrom, setDateFrom] = useState('');
  const [dateTo, setDateTo] = useState('');
  const [expandedReceipt, setExpandedReceipt] = useState<string | null>(null);
  const [downloadingId, setDownloadingId] = useState<string | null>(null);

  const loadReceipts = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const response = await fetch(`${API_BASE}/api/front/receipts?limit=100`, {
        headers: { Authorization: authorization }, cache: 'no-store',
      });
      if (!response.ok) throw new Error(await responseError(response, t.error));
      setReceipts(await response.json() as Receipt[]);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.error);
    } finally {
      setLoading(false);
    }
  }, [authorization, t.error]);

  useEffect(() => { void loadReceipts(); }, [loadReceipts]);

  const receive = async (event: FormEvent) => {
    event.preventDefault();
    setError('');
    setNotice('');
    if (!sourceFile.trim()) {
      setError(t.error);
      return;
    }
    setBusy(true);
    try {
      const response = await fetch(`${API_BASE}/api/front/receipts`, {
        method: 'POST',
        headers: { Authorization: authorization, 'Content-Type': 'application/json' },
        body: JSON.stringify({ sourceFile: sourceFile.trim() }),
      });
      if (!response.ok) throw new Error(await responseError(response, t.error));
      const receipt = await response.json() as Receipt;
      setNotice(`${t.success} · ${receipt.status} · ${receipt.acknowledgementId}`);
      setSourceFile('');
      await loadReceipts();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.error);
    } finally {
      setBusy(false);
    }
  };


  const filteredReceipts = receipts.filter(receipt => {
    const matchesStatus = statusFilter === 'ALL' || receipt.status === statusFilter;
    const haystack = [receipt.sourceFile, receipt.outputFileName, receipt.backOfficeCode,
      receipt.acknowledgementId].join(' ').toLowerCase();
    const receivedDate = new Date(receipt.receivedAt).toISOString().slice(0, 10);
    const matchesFrom = !dateFrom || receivedDate >= dateFrom;
    const matchesTo = !dateTo || receivedDate <= dateTo;
    return matchesStatus && matchesFrom && matchesTo && haystack.includes(search.trim().toLowerCase());
  });

  const downloadCsv = async (receipt: Receipt) => {
    setError('');
    setDownloadingId(receipt.acknowledgementId);
    try {
      const response = await fetch(
        `${API_BASE}/api/front/receipts/${encodeURIComponent(receipt.acknowledgementId)}/file`,
        { headers: { Authorization: authorization }, cache: 'no-store' },
      );
      if (!response.ok) throw new Error(await responseError(response, t.downloadError));
      const blob = await response.blob();
      const objectUrl = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = objectUrl;
      anchor.download = receipt.outputFileName;
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(objectUrl);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : t.downloadError);
    } finally {
      setDownloadingId(null);
    }
  };

  return <section className="users-page front-page">
    <div className="welcome">
      <div><div className="eyebrow">{t.eyebrow}</div><h1>{t.title}</h1><p>{t.intro}</p></div>
      <button className="secondary users-refresh" onClick={() => void loadReceipts()} disabled={loading || busy}><RefreshCw size={14}/>{t.refresh}</button>
    </div>

    {canReceive ? <form className="panel front-receive-panel" onSubmit={receive}>
      <div className="panel-head"><div><h2><Send size={16}/>{t.receiveTitle}</h2><p>{t.receiveHelp}</p></div></div>
      <div className="front-receive-form">
        <label className="sr-only" htmlFor="front-source-file">{t.sourceFile}</label>
        <input id="front-source-file" className="form-input" value={sourceFile}
          onChange={event => setSourceFile(event.target.value)} maxLength={260}
          placeholder="test_es.csv" disabled={busy}/>
        <button className="primary" type="submit" disabled={busy || !sourceFile.trim()}>
          <Send size={14}/>{busy ? t.sending : t.receive}
        </button>
      </div>
    </form> : <div className="user-field-help front-viewer-note">{t.adminOnly}</div>}

    {error && <div className="user-feedback error" role="alert">{error}</div>}
    {notice && <div className="user-feedback success" role="status">{notice}</div>}

    <section className="panel front-receipts-panel">
      <div className="panel-head"><div><h2><FileCheck2 size={16}/>{t.history}</h2><p>{receipts.length} · FRONT</p></div></div>
      <div className="front-filter-toolbar">
        <label className="front-search"><Search size={14}/><input value={search} onChange={event => setSearch(event.target.value)} placeholder={t.search}/></label>
        <select className="pipeline-select front-status-filter" value={statusFilter} onChange={event => setStatusFilter(event.target.value)} aria-label={t.all}>
          <option value="ALL">{t.all}</option><option value="ACCEPTED">{t.accepted}</option><option value="REJECTED">{t.rejected}</option>
        </select>
        <label className="front-date-filter"><span>{t.from}</span><input type="date" value={dateFrom} max={dateTo || undefined} onChange={event => setDateFrom(event.target.value)}/></label>
        <label className="front-date-filter"><span>{t.to}</span><input type="date" value={dateTo} min={dateFrom || undefined} onChange={event => setDateTo(event.target.value)}/></label>
      </div>
      {loading ? <div className="empty">{t.loading}</div> : receipts.length === 0 ? <div className="empty">{t.empty}</div> : filteredReceipts.length === 0 ? <div className="empty">{t.noMatches}</div> :
        <div className="front-receipts-list">
          {filteredReceipts.map(receipt => <article className="front-receipt" key={receipt.acknowledgementId}>
            <div className="front-receipt-top">
              <div className="front-receipt-file"><FileCheck2 size={16}/><div><strong>{receipt.outputFileName}</strong><small>{receipt.sourceFile} · {receipt.backOfficeCode}</small></div></div>
              <span className={`front-status ${receipt.status === 'ACCEPTED' ? 'accepted' : 'rejected'}`}>
                {receipt.status === 'ACCEPTED' ? <CheckCircle2 size={13}/> : <XCircle size={13}/>}
                {receipt.status === 'ACCEPTED' ? t.accepted : t.rejected}
              </span>
            </div>
            <div className="front-receipt-metrics">
              <span><b>{receipt.recordCount}</b> {t.count}</span>
              <span className="front-metric-good">{receipt.acceptedCount} {t.valid}</span>
              <span className="front-metric-bad">{receipt.rejectedCount} {t.invalid}</span>
              <span className="front-receipt-date">{dateLabel(receipt.receivedAt, language)}</span>
            </div>
            <div className="front-receipt-meta">
              <div><small>{t.ack}</small><code>{receipt.acknowledgementId}</code></div>
              <div><small>{t.hash}</small><code>{receipt.payloadSha256}</code></div>
            </div>
            <div className="front-receipt-actions">
              <button className="secondary" type="button" onClick={() => setExpandedReceipt(current => current === receipt.acknowledgementId ? null : receipt.acknowledgementId)}>
                <Eye size={13}/>{expandedReceipt === receipt.acknowledgementId ? t.hideDetail : t.detail}
              </button>
              <button className="secondary" type="button" onClick={() => void downloadCsv(receipt)} disabled={downloadingId === receipt.acknowledgementId}>
                <Download size={13}/>{downloadingId === receipt.acknowledgementId ? t.downloading : t.download}
              </button>
            </div>
            {expandedReceipt === receipt.acknowledgementId && <div className="front-detail-panel">
              <div><small>{t.sourceFile}</small><code>{receipt.sourceFile}</code></div>
              <div><small>{t.file}</small><code>{receipt.outputFileName}</code></div>
              <div><small>{t.backOffice}</small><code>{receipt.backOfficeCode}</code></div>
              <div><small>{t.received}</small><code>{dateLabel(receipt.receivedAt, language)}</code></div>
              <div><small>{t.ack}</small><code>{receipt.acknowledgementId}</code></div>
              <div><small>{t.hash}</small><code>{receipt.payloadSha256}</code></div>
              {receipt.rejectionReason && <div className="front-rejection-reason"><b>{t.reason}</b>{receipt.rejectionReason}</div>}
            </div>}
          </article>)}
        </div>}
    </section>
  </section>;
}
