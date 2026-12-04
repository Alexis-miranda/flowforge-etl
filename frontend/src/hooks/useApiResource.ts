import { useCallback, useEffect, useRef, useState } from 'react';
import { isAbort } from '../api/client';

export type ResourceState<T> = {
  /** Last successful value; kept while a refresh is in flight so polling does not flicker. */
  data: T | undefined;
  /** The last failure, cleared by the next success. */
  error: Error | null;
  /** True until the first response for the current inputs arrives. */
  loading: boolean;
  reload: () => void;
};

type Options = {
  /** Re-fetch every N milliseconds while mounted. */
  refreshMs?: number;
  /** When false nothing is fetched (e.g. a section the user's role cannot read). */
  enabled?: boolean;
};

/**
 * Loads one API resource with loading, success and error states.
 *
 * Each request gets an AbortController: changing the inputs, unmounting or a newer poll
 * cancels the older request, so a slow response can never overwrite a newer one.
 * `key` identifies the inputs; when it changes, the previous data is dropped.
 */
export function useApiResource<T>(
  key: string,
  load: (signal: AbortSignal) => Promise<T>,
  { refreshMs, enabled = true }: Options = {},
): ResourceState<T> {
  const [state, setState] = useState<{ key: string; data?: T; error: Error | null; loading: boolean }>(
    { key, error: null, loading: enabled });
  const [reloadToken, setReloadToken] = useState(0);
  // Keep the newest closure without making it an effect dependency.
  const loadRef = useRef(load);
  loadRef.current = load;

  useEffect(() => {
    if (!enabled) return;
    let mounted = true;
    let controller: AbortController | null = null;

    const run = () => {
      controller?.abort();
      const current = new AbortController();
      controller = current;
      loadRef.current(current.signal)
        .then(data => {
          if (mounted && !current.signal.aborted) setState({ key, data, error: null, loading: false });
        })
        .catch((failure: unknown) => {
          if (!mounted || current.signal.aborted || isAbort(failure)) return;
          const error = failure instanceof Error ? failure : new Error(String(failure));
          setState(previous => ({
            key, data: previous.key === key ? previous.data : undefined, error, loading: false,
          }));
        });
    };

    setState(previous => previous.key === key
      ? { ...previous, loading: previous.data === undefined }
      : { key, error: null, loading: true });
    run();
    const timer = refreshMs ? window.setInterval(run, refreshMs) : undefined;
    return () => {
      mounted = false;
      controller?.abort();
      if (timer !== undefined) window.clearInterval(timer);
    };
  }, [key, reloadToken, refreshMs, enabled]);

  const reload = useCallback(() => setReloadToken(token => token + 1), []);
  const current = state.key === key;
  return {
    data: current ? state.data : undefined,
    error: current ? state.error : null,
    loading: enabled && (!current || state.loading),
    reload,
  };
}
