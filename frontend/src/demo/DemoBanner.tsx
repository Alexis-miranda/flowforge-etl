import { useApp } from '../app/AppProvider';

const TEXT = {
  es: { label: 'Demo con datos simulados', detail: 'Sin backend: los datos viven en tu navegador y se reinician al recargar.', code: 'Código' },
  en: { label: 'Demo with simulated data', detail: 'No backend: the data lives in your browser and resets on reload.', code: 'Source' },
  fr: { label: 'Démo avec données simulées', detail: 'Sans backend : les données vivent dans votre navigateur et sont réinitialisées au rechargement.', code: 'Code' },
} as const;

const REPOSITORY_URL = 'https://github.com/Alexis-miranda/flowforge-etl';

/** Small fixed badge so nobody mistakes the public demo for a live system. */
export function DemoBanner() {
  const { language } = useApp();
  const text = TEXT[language];
  return <aside className="demo-banner" role="note" aria-label={text.label} title={text.detail}>
    <span className="demo-banner-dot" aria-hidden="true"/>
    <span>{text.label}</span>
    <a href={REPOSITORY_URL} target="_blank" rel="noreferrer">{text.code}</a>
  </aside>;
}
