import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach } from 'vitest';
import { setCredentials } from '../api/client';

afterEach(() => {
  cleanup();
  setCredentials(null);
  localStorage.clear();
});
