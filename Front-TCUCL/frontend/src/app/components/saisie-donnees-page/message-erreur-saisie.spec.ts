import { messageErreurSaisie } from './message-erreur-saisie';

describe('Messages de validation métier', () => {
  it('présente le message métier renvoyé par le backend', () => {
    expect(messageErreurSaisie({ status: 409, error: 'Taux de fuite invalide' })).toBe('Taux de fuite invalide');
  });

  it('ne présente pas le détail technique issu d’une erreur serveur', () => {
    expect(messageErreurSaisie({ status: 500, error: 'SQL secret' })).not.toContain('SQL secret');
  });
});
