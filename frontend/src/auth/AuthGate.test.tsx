import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { AppProvider } from '../app/AppProvider';
import { hasCredentials } from '../api/client';
import { mockApi } from '../test/fetchMock';
import { AuthGate } from './AuthGate';
import { AuthProvider } from './AuthProvider';

describe('login', () => {
  it('rejects wrong credentials without keeping them', async () => {
    mockApi(() => ({ status: 401 }));
    const user = userEvent.setup();
    render(<AppProvider><AuthProvider><AuthGate><p>inside</p></AuthGate></AuthProvider></AppProvider>);

    await user.type(screen.getByLabelText('Usuario'), 'tester');
    await user.type(screen.getByLabelText('Contraseña'), 'wrong-password');
    await user.click(screen.getByRole('button', { name: 'Entrar' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Usuario o contraseña incorrectos.');
    expect(screen.queryByText('inside')).not.toBeInTheDocument();
    expect(hasCredentials()).toBe(false);
  });

  it('explains when the API is down', async () => {
    mockApi(() => 'offline');
    const user = userEvent.setup();
    render(<AppProvider><AuthProvider><AuthGate><p>inside</p></AuthGate></AuthProvider></AppProvider>);

    await user.type(screen.getByLabelText('Usuario'), 'tester');
    await user.type(screen.getByLabelText('Contraseña'), 'LongPassword123!');
    await user.click(screen.getByRole('button', { name: 'Entrar' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo conectar con la API');
  });
});
