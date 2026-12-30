import { APP_INITIALIZER, ApplicationConfig, provideZoneChangeDetection } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { OAuthStorage, provideOAuthClient } from 'angular-oauth2-oidc';

import { routes } from './app.routes';
import { authInterceptor } from './core/auth.interceptor';
import { IdentityService } from './core/identity.service';
import { SharedAuthStorage } from './core/shared-auth-storage';

export const appConfig: ApplicationConfig = {
  providers: [
    provideZoneChangeDetection({ eventCoalescing: true }),
    provideRouter(routes),
    provideHttpClient(withFetch(), withInterceptors([authInterceptor])),
    provideOAuthClient(),
    { provide: OAuthStorage, useClass: SharedAuthStorage },
    {
      provide: APP_INITIALIZER,
      multi: true,
      deps: [IdentityService],
      useFactory: (identity: IdentityService) => () => identity.init()
    }
  ]
};
