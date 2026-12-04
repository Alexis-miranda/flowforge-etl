import { BrowserRouter } from 'react-router-dom';
import { AppProvider } from './app/AppProvider';
import { AuthProvider } from './auth/AuthProvider';
import { AuthGate } from './auth/AuthGate';
import { AppRoutes } from './AppRoutes';

export default function App() {
  return <AppProvider><AuthProvider><AuthGate>
    <BrowserRouter><AppRoutes/></BrowserRouter>
  </AuthGate></AuthProvider></AppProvider>;
}
