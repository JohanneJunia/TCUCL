import { Injectable } from '@angular/core';
import { HttpClient, HttpResponse } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ApiEndpoints } from './api-endpoints';
import { AuthService } from './auth.service';

export interface SyntheseEgesResult {
  emissionFugitivesGlobal: number | null;
  energieGlobal: number | null;
  mobiliteDomicileTravailGlobal: number | null;
  autreMobiliteFrGlobal: number | null;
  mobiliteInternationalGlobal: number | null;
  batimentParkingGlobal: number | null;
  numeriqueGlobal: number | null;
  autreImmobilisationGlobal: number | null;
  achatGlobal: number | null;
  dechetGlobal: number | null;
  bilanCarboneTotalGlobal: number | null;
  emissionEvitee?: number | null;
  /** Sum of scope/poste values returned by the API */
  bilanCarboneTotalScope?: number | null;
  /** Scope/poste values */
  emissionDirecteCombustion?: number | null;
  emissionDirecteMoteurThermique?: number | null;
  emissionDirecteHorsEnergie?: number | null;
  emissionDirecteFugitives?: number | null;
  emissionBiomasse?: number | null;
  emissionIndirecteConsoElec?: number | null;
  emissionIndirecteConsoVapeurChaleurFroid?: number | null;
  emissionNonIncluseDansDirectOuIndirecte?: number | null;
  achatProduitOuService?: number | null;
  immobilisationBien?: number | null;
  dechet?: number | null;
  transportMarchandiseAmont?: number | null;
  deplacementProfessionnel?: number | null;
  leasingAmont?: number | null;
  investissement?: number | null;
  transportVisiteursClients?: number | null;
  transportMarchandiseAval?: number | null;
  utilisationProduitVendu?: number | null;
  finVieProduitVendu?: number | null;
  franchiseAval?: number | null;
  leasingAval?: number | null;
  deplacementDomicileTravail?: number | null;
  autreEmissionIndirecte?: number | null;
  consoEnergieFinale?: number | null;
  surfaceTotaleBatiments?: number | null;
  consoEnergieFinaleParM2?: number | null;
  consoEnergiePrimaireParM2?: number | null;
  intensiteCarboneParM2?: number | null;
  bilanCarboneTotalParM2?: number | null;
  bilanCarboneTotalParUsager?: number | null;
  effectifTotal?: number | null;
  bilanHistorique?: boolean;
  noteReconciliationScopes?: string | null;
  sourceBilan?: 'ARCHIVE' | 'RECALCUL' | 'RECONCILIE' | 'CONSOLIDE_MIXTE';
  dateValidationReconciliation?: string | null;
  limitesBilan?: string[];
  dechetScopeAjuste?: number | null;
  totalScopeAjuste?: number | null;
  referenceHistorique?: SyntheseEgesResult | null;
  /** Bilan réconcilié par secteur : scopes du classeur ajustés aux secteurs recalculés (indicatifs). */
  scopesAjustes?: SyntheseEgesResult | null;
  calculComplet?: boolean;
  avertissementsCalcul?: string[];
}

export function valeurCalculable(value: number | null | undefined): number {
  return typeof value === 'number' && Number.isFinite(value) ? value : 0;
}

export function avertissementsSynthese(resultat: SyntheseEgesResult): string[] {
  const messages = [...(resultat.avertissementsCalcul ?? [])];
  if (Object.values(resultat).some(value => typeof value === 'number' && !Number.isFinite(value))) {
    messages.push('Une valeur numérique non finie a été écartée.');
  }
  return resultat.calculComplet === false && !messages.length
    ? ['Certaines données ne sont pas calculables.'] : messages;
}

export function libelleTotalBilan(source: SyntheseEgesResult['sourceBilan'] | undefined, messages: string[]): string {
  if (messages.length) return 'Sous-total provisoire';
  if (source === 'RECONCILIE') return 'Total carbone réconcilié';
  if (source === 'CONSOLIDE_MIXTE') return 'Total consolidé (sources mixtes)';
  if (source === 'ARCHIVE') return 'Total carbone historique';
  return 'Bilan carbone total';
}
export function libelleSourceBilan(source: SyntheseEgesResult['sourceBilan'] | undefined): string {
  switch(source) {
    case 'ARCHIVE': return 'Bilan historique';
    case 'RECALCUL': return 'Bilan recalculé';
    case 'RECONCILIE': return 'Bilan réconcilié';
    case 'CONSOLIDE_MIXTE': return 'Bilan consolidé — sources mixtes';
    default: return '';
  }
}

export interface EntiteSyntheseItem {
  entiteId: number;
  entiteNom: string;
  entiteType: string;
  synthese: SyntheseEgesResult;
}

export interface SyntheseConsolidee {
  annee: number;
  nombreEntites: number;
  effectifTotalConsolide: number;
  bilanCarboneTotalConsolide: number;
  totalParPoste: SyntheseEgesResult;
  entites: EntiteSyntheseItem[];
}

@Injectable({ providedIn: 'root' })
export class SyntheseEgesService {
  constructor(private http: HttpClient, private auth: AuthService) {}

  getSynthese(entiteId: number, annee: number): Observable<SyntheseEgesResult> | undefined {
    const token = this.auth.getToken();
    if (!token) return undefined;
    const headers = {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`
    };
    return this.http.get<SyntheseEgesResult>(
      ApiEndpoints.SyntheseEges.getByEntite(entiteId, annee),
      { headers }
    );
  }

  getSyntheseConsolidee(annee: number): Observable<SyntheseConsolidee> | undefined {
    const token = this.auth.getToken();
    if (!token) return undefined;
    const headers = {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${token}`
    };
    return this.http.get<SyntheseConsolidee>(
      ApiEndpoints.SyntheseEges.getConsolide(annee),
      { headers } 
    );
    }

    
  exportExcel(entiteId: number, annee: number): Observable<HttpResponse<Blob>> | undefined {
    const token = this.auth.getToken();
    if (!token) return undefined;
    const headers = {
      Authorization: `Bearer ${token}`
    };
    return this.http.get(
      ApiEndpoints.SyntheseEges.exportExcel(entiteId, annee),
      { headers, responseType: 'blob', observe: 'response' }
    );
  }
}
