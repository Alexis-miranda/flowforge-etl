import { BrowserRouter } from 'react-router-dom';
import { AppProvider } from './app/AppProvider';
import { AuthProvider } from './auth/AuthProvider';
import { AuthGate } from './auth/AuthGate';
import { AppRoutes } from './AppRoutes';
import { DEMO_MODE } from './demo/demoMode';
import { DemoBanner } from './demo/DemoBanner';

export default function App() {
  // BASE_URL is "/" normally and "/flowforge-etl/" in the GitHub Pages build.
  return <AppProvider><AuthProvider><AuthGate>
    <BrowserRouter basename={import.meta.env.BASE_URL}><AppRoutes/></BrowserRouter>
  </AuthGate>{DEMO_MODE && <DemoBanner/>}</AuthProvider></AppProvider>;
}
