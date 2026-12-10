/** Les messages métier sûrs du backend sont affichés sans détail d'exception technique. */
export function messageErreurSaisie(error: {status?: number; error?: unknown}): string {
  if ([400, 409, 422].includes(error?.status ?? 0) &&
      typeof error.error === 'string' && error.error.trim()) {
    return error.error;
  }
  return "L'enregistrement a échoué. Les modifications n'ont pas été confirmées.";
}
