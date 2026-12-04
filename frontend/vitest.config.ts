import { defineConfig } from 'vitest/config';

// Same Vite pipeline as the app; jsdom provides the browser APIs the components use.
export default defineConfig({
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    css: false,
    restoreMocks: true,
  },
});
