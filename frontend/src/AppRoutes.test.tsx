import { screen, waitFor, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { header, mockApi } from './test/fetchMock';
import { execution, me, page, systemInfo } from './test/fixtures';
import { renderSignedIn } from './test/renderApp';

/** Default replies for the calls every signed-in page makes. */
function baseRoutes(roles: string[]) {
  return (url: URL) => {
    switch (url.pathname) {
      case '/api/auth/me': return { body: me(roles) };
      case '/api/system/info': return { body: systemInfo };
      case '/api/executions': return { body: page([execution()]) };
      case '/api/executions/statistics': return { body: {
        from: null, to: null, executions: 3, byStatus: { SUCCEEDED: 1, PARTIAL_SUCCESS: 1, FAILED: 1 },
        byPipeline: { cash: 3 }, totalRecords: 30, validRecords: 20, rejectedRecords: 10, rejectionRate: 1 / 3 } };
      case '/api/pipelines': return { body: [] };
      default: return undefined;
    }
  };
}

describe('application routes', () => {
  it('signs in and shows the overview with real statistics', async () => {
    const { calls } = mockApi(baseRoutes(['ADMIN']));
    await renderSignedIn('/');

    expect(await screen.findByRole('heading', { name: 'Overview' })).toBeInTheDocument();
    expect(await screen.findByText('33.3%')).toBeInTheDocument();
    const signedIn = calls.filter(call => call.url.pathname !== '/api/auth/me');
    expect(signedIn.length).toBeGreaterThan(0);
    for (const call of signedIn) expect(header(call.init, 'Authorization')).toMatch(/^Basic /);
  });

  it('hides admin sections from a VIEWER and blocks their URLs', async () => {
    mockApi(baseRoutes(['VIEWER']));
    await renderSignedIn('/users');

    const nav = await screen.findByRole('navigation', { name: 'Main navigation' });
    expect(within(nav).queryByText('Users')).not.toBeInTheDocument();
    expect(within(nav).queryByText('Sources')).not.toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent('only available to administrators');
    expect(screen.queryByRole('button', { name: 'New pipeline run' })).not.toBeInTheDocument();
  });

  it('filters executions by status on the server', async () => {
    const { calls } = mockApi(baseRoutes(['VIEWER']));
    const user = await renderSignedIn('/executions');

    expect(await screen.findByText('cash-input.csv')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Failed' }));
    await waitFor(() => expect(calls.some(call =>
      call.url.pathname === '/api/executions' && call.url.searchParams.get('status') === 'FAILED')).toBe(true));
  });

  it('opens an execution from its URL and reads records through /records', async () => {
    const id = execution().executionId;
    const { calls } = mockApi(url => {
      if (url.pathname === `/api/executions/${id}`) {
        const { pipelineType: _ignored, ...detail } = execution();
        return { body: detail };
      }
      if (url.pathname === `/api/executions/${id}/steps`) return { body: { executionId: id, status: 'PARTIAL_SUCCESS', steps: [] } };
      if (url.pathname === `/api/executions/${id}/records`) return { body: { executionId: id, sourceFile: 'cash-input.csv', records: [] } };
      return baseRoutes(['VIEWER'])(url);
    });
    await renderSignedIn(`/executions/${id}`);

    expect(await screen.findByText(id)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Results and errors' })).toHaveAttribute('href', `/executions/${id}/results`);
    await waitFor(() => {
      const kinds = calls.filter(call => call.url.pathname.endsWith('/records')).map(call => call.url.searchParams.get('kind'));
      expect(kinds.sort()).toEqual(['accepted', 'rejected']);
    });
    expect(calls.some(call => /cash-records|rejected-records/.test(call.url.pathname))).toBe(false);
  });

  it('shows rejected rows with their reasons on the results page', async () => {
    const id = execution().executionId;
    mockApi(url => {
      if (url.pathname === `/api/executions/${id}/records`) {
        const rejected = url.searchParams.get('kind') === 'rejected';
        return { body: { executionId: id, sourceFile: 'cash-input.csv', records: rejected
          ? [{ sourceRowNumber: 4, accountCode: 'ACC', adjustmentId: 'ADJ', currency: 'XXX', amount: '1', rawRecord: 'ACC,ADJ,XXX,1', rejectionReason: 'Unsupported currency: XXX' }]
          : [] } };
      }
      return baseRoutes(['VIEWER'])(url);
    });
    await renderSignedIn(`/executions/${id}/results`);

    expect(await screen.findByText('Unsupported currency: XXX')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Rejected \(1\)/ })).toHaveAttribute('aria-pressed', 'true');
  });

  it('sends history filters to the API and keeps them in the URL state', async () => {
    const { calls } = mockApi(baseRoutes(['VIEWER']));
    const user = await renderSignedIn('/history?status=FAILED');

    await waitFor(() => expect(calls.some(call =>
      call.url.pathname === '/api/executions' && call.url.searchParams.get('status') === 'FAILED'
      && call.url.searchParams.get('size') === '20')).toBe(true));
    expect(screen.getByLabelText('Status')).toHaveValue('FAILED');
    await user.click(screen.getByRole('button', { name: 'Clear' }));
    await waitFor(() => expect(calls[calls.length - 1]?.url.searchParams.get('status')).toBeNull());
  });

  it('validates and changes the signed-in user\'s password', async () => {
    const { calls } = mockApi(url => url.pathname === '/api/users/tester/password'
      ? { status: 204 } : baseRoutes(['VIEWER'])(url));
    const user = await renderSignedIn('/settings');

    await user.type(await screen.findByLabelText('New password'), 'AnotherLongPass1');
    await user.type(screen.getByLabelText('Repeat the new password'), 'Different');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(screen.getByRole('alert')).toHaveTextContent('do not match');

    await user.clear(screen.getByLabelText('Repeat the new password'));
    await user.type(screen.getByLabelText('Repeat the new password'), 'AnotherLongPass1');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText('Password changed.')).toBeInTheDocument();
    await waitFor(() => expect(calls.some(call => call.init.method === 'PUT')).toBe(true));
  });

  it('lets an ADMIN change another user\'s role', async () => {
    const { calls } = mockApi(url => {
      if (url.pathname === '/api/users') return { body: [
        { username: 'tester', role: 'ADMIN', enabled: true, createdAt: '2026-01-01T00:00:00Z' },
        { username: 'ana', role: 'VIEWER', enabled: true, createdAt: '2026-01-01T00:00:00Z' }] };
      if (url.pathname === '/api/users/ana') return { body: { username: 'ana', role: 'ADMIN', enabled: true, createdAt: '2026-01-01T00:00:00Z' } };
      return baseRoutes(['ADMIN'])(url);
    });
    const user = await renderSignedIn('/users');

    await user.selectOptions(await screen.findByLabelText('Role ana'), 'ADMIN');
    await waitFor(() => {
      const patch = calls.find(call => call.init.method === 'PATCH' && call.url.pathname === '/api/users/ana');
      expect(patch && JSON.parse(String(patch.init.body))).toEqual({ role: 'ADMIN' });
    });
    // Their own role cannot be changed from the table.
    expect(screen.queryByLabelText('Role tester')).not.toBeInTheDocument();
  });

  it('shows a clear message when the API cannot be reached', async () => {
    mockApi(url => url.pathname === '/api/auth/me' ? { body: me(['VIEWER']) } : 'offline');
    await renderSignedIn('/pipelines');
    expect(await screen.findByRole('alert')).toHaveTextContent('Could not reach the API');
    expect(await screen.findByText(/Disconnected/)).toBeInTheDocument();
  });
});
