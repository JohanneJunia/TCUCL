import { TrajectoireComponent } from './trajectoire-page.component';
import { Router } from '@angular/router';
import { AuthService } from '../../../services/auth.service';
import { SyntheseEgesService } from '../../../services/synthese-eges.service';
import { AnneeService } from '../../../services/annee.service';

describe('Indicateurs historiques (ticket 29)', () => {
  const component = new TrajectoireComponent({} as Router, {} as AuthService,
    {} as SyntheseEgesService, new AnneeService());
  it('ne fabrique plus de valeur historique en l’absence de données', () => {
    component.loadIndicators();
    for (const ligne of component.indicators.filter(i => !i.section)) {
      expect(ligne.value2019).toBe('-');
      expect(ligne.valueCurrent).toBe('-');
      expect(ligne.evolution).toBe('-');
    }
  });
  it('ne calcule pas une évolution depuis une donnée absente ou non finie', () => {
    expect(component.getEvolution(NaN, 20)).toBe('-');
    expect(component.getEvolution(0, 20)).toBe('-');
    expect(component.getEvolution(100, Infinity)).toBe('-');
    expect(component.getEvolution(100, 80)).toBe('-20%');
    expect(component.isGreen('-')).toBeFalse();
  });
});
