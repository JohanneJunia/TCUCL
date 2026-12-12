import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { LoginPageComponent } from './login-page.component';

describe('LoginPageComponent', () => {
  let component: LoginPageComponent;
  let fixture: ComponentFixture<LoginPageComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [LoginPageComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    fixture = TestBed.createComponent(LoginPageComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});

describe('LoginPageComponent : session et blocage', () => {
  async function creer(queryParams: Record<string, string>) {
    await TestBed.configureTestingModule({
      imports: [LoginPageComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap(queryParams) } } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(LoginPageComponent);
    fixture.detectChanges();
    return fixture;
  }

  it('annonce une session expirée', async () => {
    const fixture = await creer({ session: 'expiree', retour: '/achats/3' });
    expect(fixture.nativeElement.textContent).toContain('Your session has expired');
  });

  it('n\'accepte comme retour qu\'un chemin interne', () => {
    expect(LoginPageComponent.retourSur('/achats/3')).toBe('/achats/3');
    expect(LoginPageComponent.retourSur('//site-externe.example')).toBeNull();
    expect(LoginPageComponent.retourSur('https://site-externe.example')).toBeNull();
    expect(LoginPageComponent.retourSur('/login?x=1')).toBeNull();
  });

  it('affiche le délai d\'attente après trop de tentatives', async () => {
    const fixture = await creer({});
    const backend = TestBed.inject(HttpTestingController);
    fixture.componentInstance.email = 'a@b.fr';
    fixture.componentInstance.password = 'x';
    fixture.componentInstance.onLogin();
    backend.expectOne(r => r.url.endsWith('/auth/connexion'))
      .flush('Trop de tentatives.', { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '600' } });
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Too many failed attempts');
    expect(fixture.nativeElement.textContent).toContain('10 minutes');
  });
});
