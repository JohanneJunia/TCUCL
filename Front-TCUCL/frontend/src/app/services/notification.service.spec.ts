import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { NotificationService } from './notification.service';

describe('NotificationService', () => {
  let service: NotificationService;
  beforeEach(() => service = TestBed.inject(NotificationService));

  it('traduit les erreurs HTTP en messages compréhensibles', () => {
    expect(NotificationService.raison(new HttpErrorResponse({ status: 0 }))).toContain('serveur injoignable');
    expect(NotificationService.raison(new HttpErrorResponse({ status: 403 }))).toContain('droits');
    expect(NotificationService.raison(new HttpErrorResponse({ status: 400, error: 'Valeur négative refusée.' })))
      .toBe('Valeur négative refusée.');
    expect(NotificationService.raison(new HttpErrorResponse({ status: 409, error: { message: 'Conflit de version.' } })))
      .toBe('Conflit de version.');
    expect(NotificationService.raison(new HttpErrorResponse({ status: 500, error: '<html>Whitelabel</html>' })))
      .toContain('erreur du serveur (500)');
  });

  it('n\'affiche rien pour une session expirée, déjà traitée par l\'intercepteur', () => {
    service.erreurHttp(new HttpErrorResponse({ status: 401 }), 'Enregistrement');
    expect(service.messages().length).toBe(0);
  });

  it('affiche un message une seule fois puis le retire après un délai', fakeAsync(() => {
    const err = new HttpErrorResponse({ status: 500 });
    service.erreurHttp(err, 'Enregistrement des achats');
    service.erreurHttp(err, 'Enregistrement des achats');
    expect(service.messages().length).toBe(1);
    expect(service.messages()[0].texte).toContain('Enregistrement des achats');
    tick(NotificationService.DUREE_MS);
    expect(service.messages().length).toBe(0);
  }));
});
