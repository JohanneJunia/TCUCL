import {
  AfterViewInit,
  Component,
  ElementRef,
  HostListener,
  Input,
  OnInit,
  QueryList,
  ViewChild,
  ViewChildren,
  ChangeDetectorRef
} from '@angular/core';
import { Router } from '@angular/router';
import { OngletService } from './onglet.service';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../services/auth.service';
import { AnneeService } from '../../services/annee.service';
import { Subscription } from 'rxjs';
import { ONGLET_ROUTES } from '../../constants/onglet-routes';
import { ONGLET_KEYS } from '../../constants/onglet-keys';
import { MatButton } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';

type YearRange = { label: string; value: number };

@Component({
  selector: 'app-header-saisie-donnees',
  standalone: true,
  imports: [CommonModule, FormsModule, MatButton, MatIconModule],
  templateUrl: './header-saisie-donnees.component.html',
  styleUrls: ['./header-saisie-donnees.component.scss']
})
export class HeaderSaisieDonneesComponent implements OnInit, AfterViewInit {
  constructor(private router: Router, private ongletService: OngletService, private auth: AuthService, private yearService: AnneeService, private cdr: ChangeDetectorRef) {
    this.currentYear = this.yearService.getCurrentAcademicYear();
    this.selectedYear = this.currentYear;
    const user = this.auth.getUserInfo()();
    const superAdminEntiteId = user?.superAdmin ? this.ongletService.getSelectedEntiteId() : null;
    if (superAdminEntiteId) {
      this.entiteId = superAdminEntiteId;
    } else if (user?.entiteId) {
      this.entiteId = user.entiteId;
    } else {
      console.error('Impossible de récupérer l’entiteId de l’utilisateur.');
    }
  }

  @Input() PageTitle: string = '';
  @Input() LogoSrc: string = '';
  @Input() entiteId!: number;

  ongletIdMap: { [key: string]: number } = {};

  tabs = Object.keys(ONGLET_ROUTES);
  startIndex = 0;
  visibleCount = 13;

  activeTab: string | null = null;
  currentYear: number;
  selectedYear: number;
  ongletYear: number = 0;
  years: YearRange[] = [];

  @ViewChild('tabsContainer') tabsContainer!: ElementRef<HTMLDivElement>;
  @ViewChild('tabsElement') tabsRef!: ElementRef<HTMLDivElement>; // nom changé
  @ViewChildren('tabBtn') tabButtons!: QueryList<ElementRef<HTMLButtonElement>>;
  private yearSub?: Subscription;
  private idsSub?: Subscription;
  erreurAnnee = '';

  ngOnInit(): void {
    this.currentYear = this.yearService.getCurrentAcademicYear();
    this.years = Array.from({ length: this.currentYear - 2018 }, (_, i) => {
      const end = this.currentYear - i;
      const start = end - 1;
      return { label: `${start}-${end}`, value: end };
    });

    this.ongletYear = this.yearService.getSelectedYear();
    this.yearSub = this.yearService.selectedYear$.subscribe((year: number) => {
      const changement = this.ongletYear !== 0 && this.ongletYear !== year;
      this.selectedYear = year;
      this.loadOngletIds(changement);
    });

  }

  onYearChange(newYear: number): void {
    this.yearService.setSelectedYear(Number(newYear));
  }

  ngAfterViewInit(): void {
    this.updateVisibleCount();
    this.cdr.detectChanges();
  }

  @HostListener('window:resize')
  onResize() {
    this.updateVisibleCount();
  }

  updateVisibleCount() {
    if (!this.tabsContainer || this.tabButtons.length === 0) return;

    const containerWidth = this.tabsContainer.nativeElement.offsetWidth;
    const tabWidth = this.tabButtons.first.nativeElement.offsetWidth;
    const gap = parseFloat(getComputedStyle(this.tabsRef.nativeElement).gap || '0');

    const count = Math.floor((containerWidth + gap) / (tabWidth + gap));
    this.visibleCount = Math.max(1, Math.min(this.tabs.length, count));

    if (this.startIndex + this.visibleCount > this.tabs.length) {
      this.startIndex = Math.max(0, this.tabs.length - this.visibleCount);
    }
  }

  loadOngletIds(naviguer = false): void {
    const annee = this.selectedYear;
    this.idsSub?.unsubscribe();
    this.ongletIdMap = {};
    this.erreurAnnee = '';
    this.idsSub = this.ongletService.getOngletIds(this.entiteId, annee)?.subscribe({
      next: (result: { [key: string]: number }) => {
        if (!result[ONGLET_KEYS.MobInternationale] && result['mobInternationalOnglet']) {
          result[ONGLET_KEYS.MobInternationale] = result['mobInternationalOnglet'];
          delete result['mobInternationalOnglet'];
        }
        const onglet = this.router.url.split(/[/?#]/).filter(Boolean)[0];
        if (naviguer && onglet && !result[onglet]) {
          this.retablirAnnee('Aucun onglet disponible pour cette année.');
          return;
        }
        this.ongletIdMap = result;
        this.ongletYear = annee;
        if (naviguer && onglet && result[onglet]) {
          this.router.navigate(['/', onglet, result[onglet]]);
        }
      },
      error: () => { this.retablirAnnee('Impossible de charger les onglets de cette année.'); }
    });
  }

  private retablirAnnee(message: string): void {
    if (this.selectedYear !== this.ongletYear) this.yearService.setSelectedYear(this.ongletYear);
    this.erreurAnnee = message;
  }

  ngOnDestroy(): void {
    this.yearSub?.unsubscribe();
    this.idsSub?.unsubscribe();
  }

  visibleTabs() {
    return this.tabs.slice(this.startIndex, this.startIndex + this.visibleCount);
  }

  navigateTo(tab: string) {

    const urlPart = this.tabToRoute[tab];
    if (!urlPart) {
      console.error('Tab non reconnu:', tab);
      return;
    }

    const ongletId = this.ongletIdMap[urlPart];
    if (!ongletId) {
      console.error('ID introuvable pour l\'onglet', urlPart);
      return;
    }

    this.activeTab = tab;
    this.router.navigate([`/${urlPart}/${ongletId}`]);
  }

  navigateToDashboard() {
    this.router.navigate(['/dashboard']);
  }

  tabToRoutePublic(tab: string): string { return this.tabToRoute[tab]; }

  getTabClass(tab: string) {
    return this.activeTab === tab ? 'tab active' : 'tab';
  }

  goToTrajectoire() {
    this.router.navigate([`/trajectoire`]);
  }

  goToSynthese() {
    this.router.navigate(['/synthese-eges']);
  }

  // NEW: direct access to dev/demo pages
  goToOutilSuivi() {
    this.router.navigate(['/outil-de-suivi']);
  }
  goToTrajectoireCarbone() {
    this.router.navigate(['/trajectoire-carbone']);
  }
  goToPilotageScenario() {
    this.router.navigate(['/pilotage-scenario']);
  }

  private tabToRoute = ONGLET_ROUTES;

}
