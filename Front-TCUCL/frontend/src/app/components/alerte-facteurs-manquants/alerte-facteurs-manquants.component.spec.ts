import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AlerteFacteursManquantsComponent } from './alerte-facteurs-manquants.component';
import { FacteursManquantsService } from '../../services/facteurs-manquants.service';

describe('AlerteFacteursManquantsComponent', () => {
  beforeEach(() => TestBed.configureTestingModule({
    imports: [AlerteFacteursManquantsComponent],
    providers: [provideRouter([])],
  }));

  it('n\'affiche rien sans facteur manquant', () => {
    const fixture = TestBed.createComponent(AlerteFacteursManquantsComponent);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[role="alert"]')).toBeNull();
  });

  it('affiche le nombre et le détail des facteurs absents', () => {
    TestBed.inject(FacteursManquantsService).enregistrer('3', 'ENERGIE%20%2F%20Gaz%20(2024)');
    const fixture = TestBed.createComponent(AlerteFacteursManquantsComponent);
    fixture.detectChanges();
    const alerte: HTMLElement = fixture.nativeElement.querySelector('[role="alert"]');
    expect(alerte.textContent).toContain('3 facteurs d\'émission');
    expect(alerte.textContent).toContain('ENERGIE / Gaz (2024)');
    expect(alerte.textContent).toContain('et 2 autre(s)');
  });
});
