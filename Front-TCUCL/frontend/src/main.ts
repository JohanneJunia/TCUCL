import { bootstrapApplication } from '@angular/platform-browser';
import { AppComponent } from './app/app.component';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { facteursManquantsInterceptor } from './app/interceptors/facteurs-manquants.interceptor';
import { sessionExpireeInterceptor } from './app/interceptors/session-expiree.interceptor';
import { AppRouter } from './app/app.routes';
import { provideCharts, withDefaultRegisterables } from 'ng2-charts';

bootstrapApplication(AppComponent, {
  providers: [
    provideHttpClient(withInterceptors([sessionExpireeInterceptor, facteursManquantsInterceptor])),
    AppRouter,
    provideCharts(withDefaultRegisterables())
  ],
}).catch(err => console.error(err));
