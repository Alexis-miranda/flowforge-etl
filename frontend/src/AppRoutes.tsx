import { Route, Routes } from 'react-router-dom';
import { AppLayout } from './layout/AppLayout';
import { DashboardPage } from './pages/DashboardPage';
import { ExecutionDetailPage } from './pages/ExecutionDetailPage';
import { ExecutionResultsPage } from './pages/ExecutionResultsPage';
import { ExecutionsPage } from './pages/ExecutionsPage';
import { HistoryPage } from './pages/HistoryPage';
import { PipelinesPage } from './pages/PipelinesPage';
import { FrontPage, NotFoundPage, SourcesPage, UsersPage } from './pages/SectionPages';
import { SettingsPage } from './pages/SettingsPage';

/** Every view has its own URL, so a page can be reloaded, bookmarked or shared. */
export function AppRoutes() {
  return <Routes>
    <Route element={<AppLayout/>}>
      <Route index element={<DashboardPage/>}/>
      <Route path="pipelines" element={<PipelinesPage/>}/>
      <Route path="executions" element={<ExecutionsPage/>}/>
      <Route path="executions/:id" element={<ExecutionDetailPage/>}/>
      <Route path="executions/:id/results" element={<ExecutionResultsPage/>}/>
      <Route path="history" element={<HistoryPage/>}/>
      <Route path="users" element={<UsersPage/>}/>
      <Route path="sources" element={<SourcesPage/>}/>
      <Route path="front" element={<FrontPage/>}/>
      <Route path="settings" element={<SettingsPage/>}/>
      <Route path="*" element={<NotFoundPage/>}/>
    </Route>
  </Routes>;
}
