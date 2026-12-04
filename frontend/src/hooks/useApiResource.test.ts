import { act, renderHook, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { useApiResource } from './useApiResource';

describe('useApiResource', () => {
  it('goes from loading to success', async () => {
    const { result } = renderHook(() => useApiResource('k', async () => 42));
    expect(result.current.loading).toBe(true);
    await waitFor(() => expect(result.current.data).toBe(42));
    expect(result.current.loading).toBe(false);
    expect(result.current.error).toBeNull();
  });

  it('reports errors', async () => {
    const { result } = renderHook(() => useApiResource('k', async () => { throw new Error('boom'); }));
    await waitFor(() => expect(result.current.error?.message).toBe('boom'));
    expect(result.current.loading).toBe(false);
  });

  it('aborts the previous request when the key changes, so a late answer cannot win', async () => {
    const signals: AbortSignal[] = [];
    let resolveFirst: (value: string) => void = () => {};
    const { result, rerender } = renderHook(({ id }) => useApiResource(id, signal => {
      signals.push(signal);
      return id === 'a' ? new Promise<string>(resolve => { resolveFirst = resolve; }) : Promise.resolve('b-data');
    }), { initialProps: { id: 'a' } });

    rerender({ id: 'b' });
    await waitFor(() => expect(result.current.data).toBe('b-data'));
    expect(signals[0].aborted).toBe(true);

    await act(async () => resolveFirst('a-data'));
    expect(result.current.data).toBe('b-data');
  });

  it('reloads on demand and keeps the old data meanwhile', async () => {
    let count = 0;
    const { result } = renderHook(() => useApiResource('k', async () => ++count));
    await waitFor(() => expect(result.current.data).toBe(1));
    act(() => result.current.reload());
    expect(result.current.data).toBe(1);
    await waitFor(() => expect(result.current.data).toBe(2));
  });

  it('does nothing when disabled', () => {
    const load = vi.fn(async () => 1);
    const { result } = renderHook(() => useApiResource('k', load, { enabled: false }));
    expect(load).not.toHaveBeenCalled();
    expect(result.current.loading).toBe(false);
  });
});
