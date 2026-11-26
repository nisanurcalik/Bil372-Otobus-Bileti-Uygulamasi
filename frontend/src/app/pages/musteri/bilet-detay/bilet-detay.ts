import { DatePipe } from '@angular/common';
import { Component, effect, inject, signal, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';

import { hataMesaji } from '../../../core/api';
import { BiletDetay as Detay, BiletService, YON_ETIKETI, dosyaIndir } from '../../../core/bilet.service';
import { TlPipe } from '../tl.pipe';

/*Müşteri: bilet detayı (sefer, koltuk, yolcu, ödeme) ve PDF indirme.
Aynı siparişteki diğer biletler (gidiş-dönüş eşi, diğer koltuklar) altta listelenir.
Başka bir müşterinin bilet numarası girilirse backend 404 döner.*/
@Component({
  selector: 'app-bilet-detay',
  imports: [DatePipe, RouterLink, TlPipe],
  templateUrl: './bilet-detay.html',
  styleUrls: ['../../yonetici/yonetim.scss', '../bilet.scss'],
})
export class BiletDetay {
  private api = inject(BiletService);

  protected readonly yonEtiketi = YON_ETIKETI;

  bilet = signal<Detay | null>(null);
  yukleniyor = signal(true);
  hata = signal<string | null>(null);
  indiriliyor = signal(false);

  // Aynı component içinde başka bilete geçilince (sipariş biletleri) yeniden yüklenir
  private id = toSignal(inject(ActivatedRoute).paramMap.pipe(map((p) => Number(p.get('id')))));

  constructor() {
    effect(() => {
      const id = this.id();
      if (id) untracked(() => this.yukle(id));
    });
  }

  yukle(id: number) {
    this.yukleniyor.set(true);
    this.hata.set(null);
    this.api.detay(id).subscribe({
      next: (b) => {
        this.bilet.set(b);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.bilet.set(null);
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  pdfIndir() {
    const id = this.id();
    if (!id) return;
    this.indiriliyor.set(true);
    this.api.pdf(id).subscribe({
      next: (blob) => {
        dosyaIndir(blob, `bilet-${id}.pdf`);
        this.indiriliyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.indiriliyor.set(false);
      },
    });
  }

  sure(dakika: number): string {
    const s = Math.floor(dakika / 60);
    const d = dakika % 60;
    return `${s} sa${d ? ` ${d} dk` : ''}`;
  }
}
