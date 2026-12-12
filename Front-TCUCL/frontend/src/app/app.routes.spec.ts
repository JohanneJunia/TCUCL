import { TestBed } from '@angular/core/testing';
import { Router, UrlTree, provideRouter } from '@angular/router';
import { routes } from './app.routes';

describe('Routes de l’application', () => {
  it('redirige l’ancienne page /synthese-eges vers l’onglet Synthèse de l’outil de suivi', () => {
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
    const route = routes.find(r => r.path === 'synthese-eges')!;
    expect(route.component).toBeUndefined();
    const cible = TestBed.runInInjectionContext(() => (route.redirectTo as (...a: any[]) => UrlTree)({} as any));
    expect(TestBed.inject(Router).serializeUrl(cible)).toBe('/outil-de-suivi?onglet=synthese');
  });
});
