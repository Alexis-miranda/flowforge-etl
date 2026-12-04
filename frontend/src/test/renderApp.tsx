import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { AppProvider } from '../app/AppProvider';
import { AuthGate } from '../auth/AuthGate';
import { AuthProvider } from '../auth/AuthProvider';
import { AppRoutes } from '../AppRoutes';

/** Renders the whole app at a URL and signs in through the real login form. */
export async function renderSignedIn(path: string) {
  const user = userEvent.setup();
  render(<AppProvider><AuthProvider><AuthGate>
    <MemoryRouter initialEntries={[path]}><AppRoutes/></MemoryRouter>
  </AuthGate></AuthProvider></AppProvider>);
  await user.type(screen.getByLabelText('Usuario'), 'tester');
  await user.type(screen.getByLabelText('Contraseña'), 'LongPassword123!');
  await user.click(screen.getByRole('button', { name: 'Entrar' }));
  return user;
}
