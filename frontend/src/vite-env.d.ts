/// <reference types="vite/client" />

interface ImportMetaEnv {
  /** Base URL of the API; "" means same origin. */
  readonly VITE_API_BASE_URL?: string;
  /** "true" builds the public demo, which answers every API call in the browser. */
  readonly VITE_DEMO_MODE?: string;
}
