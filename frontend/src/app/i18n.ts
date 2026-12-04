import type { Language } from './AppProvider';

export type Translations<T> = Record<Language, T>;

/** Picks the text for the active language; views keep their copy next to the code that uses it. */
export function pick<T>(language: Language, translations: Translations<T>): T {
  return translations[language] ?? translations.en;
}

export function locale(language: Language): string {
  return language === 'es' ? 'es-ES' : language === 'fr' ? 'fr-FR' : 'en-GB';
}

export function formatDateTime(value: string | null | undefined, language: Language): string {
  if (!value) return '—';
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleString(locale(language));
}
