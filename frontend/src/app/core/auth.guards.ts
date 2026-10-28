import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';

import { AuthService, Rol } from './auth.service';

// Sayfa yalnızca verilen roldeki kullanıcıya açılır; diğerleri kendi ana sayfasına yönlendirilir
export function rolGuard(rol: Rol): CanActivateFn {
  return () => {
    const auth = inject(AuthService);
    const router = inject(Router);
    const kullanici = auth.kullanici();

    if (!kullanici) return router.parseUrl('/giris');
    if (kullanici.rol !== rol) return router.parseUrl(auth.anaSayfa());
    return true;
  };
}

// Giriş/kayıt sayfaları: oturum açıksa doğrudan ana sayfaya gider
export const misafirGuard: CanActivateFn = () => {
  const auth = inject(AuthService);
  return auth.girisYapti() ? inject(Router).parseUrl(auth.anaSayfa()) : true;
};
