import { HttpInterceptorFn, HttpResponse } from '@angular/common/http';
import { inject } from '@angular/core';
import { tap } from 'rxjs';
import {
  ENTETE_FACTEURS_MANQUANTS,
  ENTETE_FACTEURS_MANQUANTS_DETAIL,
  FacteursManquantsService,
} from '../services/facteurs-manquants.service';

/** Seuls les résultats d'onglet sont concernés : la synthèse affiche déjà ses propres avertissements. */
const RESULTAT_ONGLET = /\/resultats?(\?|$)/;

export const facteursManquantsInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.method !== 'GET' || !RESULTAT_ONGLET.test(req.url)) return next(req);
  const releve = inject(FacteursManquantsService);
  const version = releve.commencerRequete(req.urlWithParams);
  return next(req).pipe(
    tap(evenement => {
      if (evenement instanceof HttpResponse) {
        releve.enregistrerSiCourante(
          version,
          evenement.headers.get(ENTETE_FACTEURS_MANQUANTS),
          evenement.headers.get(ENTETE_FACTEURS_MANQUANTS_DETAIL),
        );
      }
    }),
  );
};
