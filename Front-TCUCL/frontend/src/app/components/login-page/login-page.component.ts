import { Component, OnInit, inject } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import {AuthService} from '../../services/auth.service';
import {FormsModule} from '@angular/forms';

@Component({
  selector: 'app-login-page',
  imports: [
    FormsModule
  ],
  templateUrl: './login-page.component.html' ,
  styleUrl: './login-page.component.scss'
})
export class LoginPageComponent implements OnInit {
  email = '';
  password = '';
  loginError = false;
  showPassword = false;
  sessionExpiree = false;
  private retour: string | null = null;

  readonly authService = inject(AuthService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  ngOnInit(): void {
    const params = this.route.snapshot.queryParamMap;
    this.sessionExpiree = params.get('session') === 'expiree';
    this.retour = LoginPageComponent.retourSur(params.get('retour'));
  }

  /** N'accepte qu'un chemin interne à l'application, pour ne jamais rediriger vers un autre site. */
  static retourSur(valeur: string | null): string | null {
    if (!valeur || !valeur.startsWith('/') || valeur.startsWith('//') || valeur.startsWith('/\\')) return null;
    if (valeur.startsWith('/login')) return null;
    return valeur;
  }

  /** Minutes d'attente annoncées après trop d'échecs (arrondi supérieur). */
  get minutesAttente(): number | null {
    const secondes = this.authService.erreurConnexion()?.attenteSecondes;
    return secondes ? Math.ceil(secondes / 60) : null;
  }

  onLogin(): void {
    this.authService.login(this.email, this.password).subscribe(success => {
      if (success) {
        this.sessionExpiree = false;
        this.router.navigateByUrl(this.retour ?? '/dashboard');
      } else {
        this.loginError = true;
      }
    });
  }

  goToForgotPassword(): void {
    this.router.navigate(['/forgot-password']);
  }

  togglePasswordVisibility(): void {
    this.showPassword = !this.showPassword;
  }
}
