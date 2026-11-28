import type { RunStatus } from '../features/executions/types';
import { useApp } from '../app/AppProvider';

type StatusProps = { status: RunStatus };

export function Status({ status }: StatusProps) {
  const { t, language } = useApp();
  const labels: Record<RunStatus, string> = {
    Queued: language === 'es' ? 'En cola' : language === 'fr' ? 'En attente' : 'Queued',
    Dispatched: language === 'es' ? 'Enviado a RabbitMQ' : language === 'fr' ? 'Envoyé à RabbitMQ' : 'Dispatched',
    Running: t('running'),
    Succeeded: t('succeeded'),
    PartialSuccess: language === 'es' ? 'Éxito parcial' : language === 'fr' ? 'Succès partiel' : 'Partial success',
    Failed: t('statusFailed'),
  };
  return <span className={'status ' + status.toLowerCase()}><i />{labels[status]}</span>;
}
