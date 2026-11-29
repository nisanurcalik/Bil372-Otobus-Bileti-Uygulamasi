import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { hataMesaji } from '../../../core/api';
import { GiseService, GunlukSatis } from '../../../core/gise.service';
import { TlPipe } from '../../musteri/tl.pipe';

/*Gişe: görevlinin şubesinin günlük satış listesi.
Varsayılan bugündür (Türkiye saati, backend belirler); tarih seçilerek önceki günler de görülebilir.
İptal edilen biletler listede kalır ama ciroya katılmaz.*/
@Component({
  selector: 'app-gise-gunluk-satislar',
  imports: [DatePipe, FormsModule, TlPipe],
  templateUrl: './gunluk-satislar.html',
  styleUrls: ['../../yonetici/yonetim.scss', '../../musteri/bilet.scss', './gunluk-satislar.scss'],
})
export class GunlukSatislar {
  private api = inject(GiseService);

  rapor = signal<GunlukSatis | null>(null);
  yukleniyor = signal(true);
  hata = signal<string | null>(null);
  tarih = '';

  constructor() {
    this.yukle();
  }

  yukle(tarih?: string) {
    this.yukleniyor.set(true);
    this.hata.set(null);
    this.api.gunlukSatislar(tarih).subscribe({
      next: (r) => {
        this.rapor.set(r);
        this.tarih = r.tarih;
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  gunDegistir(fark: number) {
    const d = new Date(`${this.tarih}T12:00:00`);
    d.setDate(d.getDate() + fark);
    this.yukle(d.toISOString().slice(0, 10));
  }
}
