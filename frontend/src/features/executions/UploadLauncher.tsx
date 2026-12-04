import { useState } from 'react';
import { Plus } from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { useApp } from '../../app/AppProvider';
import { useAuth } from '../../auth/AuthProvider';
import { sourcesApi, uploadsApi } from '../../api/endpoints';
import { NewExecutionModal, type NewExecutionInput, type SourceOption } from './NewExecutionModal';

/**
 * "New pipeline run" button and its upload dialog. Shown only to ADMIN users (the API
 * rejects the upload for anyone else anyway). After a successful upload it opens the
 * new execution's page.
 */
export function UploadLauncher() {
  const { t } = useApp();
  const { isAdmin } = useAuth();
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const [sources, setSources] = useState<SourceOption[]>([]);

  if (!isAdmin) return null;

  const openModal = () => {
    setOpen(true);
    // Sources can change in another tab, so they are read each time the dialog opens.
    sourcesApi.list()
      .then(list => setSources(list.filter(source => source.enabled)))
      .catch(() => setSources([]));
  };

  const upload = async ({ file, sourceCode }: NewExecutionInput) => {
    const submission = await uploadsApi.upload(file, sourceCode);
    setOpen(false);
    navigate(`/executions/${submission.executionId}`);
  };

  return <>
    <button className="primary" onClick={openModal}><Plus size={16}/>{t('newPipelineRun')}</button>
    <NewExecutionModal open={open} notice="" sources={sources} onClose={() => setOpen(false)} onCreate={upload}/>
  </>;
}
