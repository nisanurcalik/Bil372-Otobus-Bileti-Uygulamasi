import { Component, inject } from '@angular/core';
import { ActivatedRoute, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from '../core/auth.service';
import { OnayKutusu } from './onay-kutusu';

export interface MenuOgesi {
  etiket: string;
  yol: string;
}

/*Müşteri, gişe ve yönetici modüllerinin ortak iskeleti: üst bar + sol menü + içerik.
Başlık ve menü öğeleri route'un data alanından gelir (bkz. app.routes.ts).*/
@Component({
  selector: 'app-panel',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, OnayKutusu],
  templateUrl: './panel.html',
  styleUrl: './panel.scss',
})
export class Panel {
  protected auth = inject(AuthService);
  private route = inject(ActivatedRoute);

  protected baslik: string = this.route.snapshot.data['baslik'];
  protected menu: MenuOgesi[] = this.route.snapshot.data['menu'];
}
