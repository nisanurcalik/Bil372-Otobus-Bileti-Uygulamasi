import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';

import { API_URL } from './api';
import { AuthService } from './auth.service';

/*Backend'e giden her isteğe token'ı ekler.
Token geçersiz/süresi dolmuşsa backend 401 döner; bu durumda oturum kapatılıp giriş sayfasına gidilir.*/
export const authInterceptor: HttpInterceptorFn = (istek, sonraki) => {
  const auth = inject(AuthService);
  const token = auth.token();

  const yeniIstek =
    token && istek.url.startsWith(API_URL)
      ? istek.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
      : istek;

  return sonraki(yeniIstek).pipe(
    catchError((hata) => {
      if (token && hata instanceof HttpErrorResponse && hata.status === 401) {
        auth.cikis();
      }
      return throwError(() => hata);
    }),
  );
};
