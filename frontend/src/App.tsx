import Dashboard from './pages/Dashboard';
import { AppProvider } from './app/AppProvider';
import { AuthProvider } from './auth/AuthProvider';
import { AuthGate } from './auth/AuthGate';

export default function App() {
  return <AppProvider><AuthProvider><AuthGate><Dashboard /></AuthGate></AuthProvider></AppProvider>;
}
