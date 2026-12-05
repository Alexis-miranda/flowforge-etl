/**
 * True only in a build made with VITE_DEMO_MODE=true (the public GitHub Pages demo).
 *
 * Vite replaces import.meta.env.* at build time, so in a normal build this is the literal
 * `false`: the bundler drops every `if (DEMO_MODE)` branch and the demo code never ships.
 */
export const DEMO_MODE: boolean = import.meta.env.VITE_DEMO_MODE === 'true';

/** Credentials shown on the demo login screen. Any non-empty pair is accepted anyway. */
export const DEMO_CREDENTIALS = { username: 'demo', password: 'demo' } as const;
