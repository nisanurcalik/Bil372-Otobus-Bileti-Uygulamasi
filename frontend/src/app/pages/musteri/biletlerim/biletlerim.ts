import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { hataMesaji } from '../../../core/api';
import { BiletOzeti, BiletService, YON_ETIKETI, dosyaIndir } from '../../../core/bilet.service';
import { TlPipe } from '../tl.pipe';

type Sekme = 'gelecek' | 'gecmis';

/*Müşteri: Biletlerim.
Biletler kalkış zamanına göre iki sekmeye ayrılır (geçmiş/gelecek bilgisi backend'den gelir):
  Gelecek → en yakın kalkış başta
  Geçmiş  → en son seyahat başta
İptal edilen biletler de listelenir, üzerinde "İptal" etiketi görünür.*/
@Component({
  selector: 'app-biletlerim',
  imports: [DatePipe, RouterLink, TlPipe],
  templateUrl: './biletlerim.html',
  styleUrls: ['../../yonetici/yonetim.scss', '../bilet.scss'],
})
export class Biletlerim {
  private api = inject(BiletService);

  protected readonly yonEtiketi = YON_ETIKETI;

  biletler = signal<BiletOzeti[]>([]);
  yukleniyor = signal(true);
  hata = signal<string | null>(null);
  indiriliyor = signal<number | null>(null);
  sekme = signal<Sekme>('gelecek');

  gelecek = computed(() =>
    this.biletler()
      .filter((b) => !b.gecmis)
      .sort((a, b) => a.kalkisZamani.localeCompare(b.kalkisZamani) || a.koltukNo - b.koltukNo),
  );
  gecmis = computed(() => this.biletler().filter((b) => b.gecmis)); // backend zaten yeniden eskiye sıralı
  gosterilen = computed(() => (this.sekme() === 'gelecek' ? this.gelecek() : this.gecmis()));

  constructor() {
    this.api.biletlerim().subscribe({
      next: (liste) => {
        this.biletler.set(liste);
        this.yukleniyor.set(false);
        // Yaklaşan bilet yoksa doğrudan geçmiş sekmesi açılır
        if (!liste.some((b) => !b.gecmis) && liste.length > 0) this.sekme.set('gecmis');
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  pdfIndir(bilet: BiletOzeti) {
    this.hata.set(null);
    this.indiriliyor.set(bilet.biletId);
    this.api.pdf(bilet.biletId).subscribe({
      next: (blob) => {
        dosyaIndir(blob, `bilet-${bilet.biletId}.pdf`);
        this.indiriliyor.set(null);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.indiriliyor.set(null);
      },
    });
  }
}
