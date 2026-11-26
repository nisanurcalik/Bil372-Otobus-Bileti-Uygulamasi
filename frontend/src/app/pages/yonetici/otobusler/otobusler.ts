import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';

import { hataMesaji } from '../../../core/api';
import { OnayService } from '../../../core/onay.service';
import { Koltuk, KoltukDuzeni, Otobus, YoneticiService } from '../../../core/yonetici.service';

// Koltuk planındaki bir hücre: koltuk, koridor ya da (son sıra eksikse) boş yer
type Hucre = Koltuk | 'koridor' | null;

// Düzene göre önerilen koltuk sayısı (yönetici değiştirebilir)
const ONERILEN_SAYI: Record<KoltukDuzeni, number> = { '2+1': 39, '2+2': 40 };

/*Plakayı backend'in kaydedeceği biçime getirir (OtobusService.plakaDuzenle ile aynı kural):
il kodu (01–81) + 1–3 harf + 2–4 rakam; "06tst001" → "06 TST 001". Geçersizse null.*/
export function plakaDuzenle(girilen: string): string | null {
  const m = /^(\d{2})([A-Z]{1,3})(\d{2,4})$/.exec(girilen.replace(/\s+/g, '').toUpperCase());
  if (!m) return null;
  const il = Number(m[1]);
  if (il < 1 || il > 81) return null;
  return `${m[1]} ${m[2]} ${m[3]}`;
}

/*Yönetici: otobüs ekleme ve listeleme.
Otobüs eklenince koltukları backend'de aynı transaction içinde otomatik oluşturulur.
Listeden "Koltuklar" seçilince koltuk planı çizilir:
  2+1 → [tekli] koridor [çiftli][çiftli]
  2+2 → [çiftli][çiftli] koridor [çiftli][çiftli]*/
@Component({
  selector: 'app-otobusler',
  imports: [FormsModule],
  templateUrl: './otobusler.html',
  styleUrls: ['../yonetim.scss', './otobusler.scss'],
})
export class Otobusler {
  private api = inject(YoneticiService);
  private onay = inject(OnayService);

  otobusler = signal<Otobus[]>([]);
  yukleniyor = signal(true);
  gonderiliyor = signal(false);
  hata = signal<string | null>(null);
  basari = signal<string | null>(null);

  // Form alanları
  plaka = '';
  model = '';
  koltukDuzeni: KoltukDuzeni = '2+1';
  koltukSayisi: number | null = ONERILEN_SAYI['2+1'];

  // Koltuk planı gösterilen otobüs
  secili = signal<Otobus | null>(null);
  koltuklar = signal<Koltuk[]>([]);

  siralar = computed<Hucre[][]>(() => {
    const otobus = this.secili();
    const koltuklar = this.koltuklar();
    if (!otobus) return [];

    const sirada = otobus.koltukDuzeni === '2+1' ? 3 : 4;
    const siralar: Hucre[][] = [];
    for (let i = 0; i < koltuklar.length; i += sirada) {
      const k = (j: number): Koltuk | null => koltuklar[i + j] ?? null;
      siralar.push(
        otobus.koltukDuzeni === '2+1'
          ? [k(0), 'koridor', k(1), k(2)]
          : [k(0), k(1), 'koridor', k(2), k(3)],
      );
    }
    return siralar;
  });

  constructor() {
    this.yukle();
  }

  yukle() {
    this.api.otobusler().subscribe({
      next: (liste) => {
        this.otobusler.set(liste);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  duzenDegisti(duzen: KoltukDuzeni) {
    this.koltukDuzeni = duzen;
    this.koltukSayisi = ONERILEN_SAYI[duzen];
  }

  // Plaka alanının altındaki önizleme: boşken gösterilmez, geçersizse uyarı verilir
  plakaOnizleme(): { gecerli: boolean; metin: string } | null {
    if (!this.plaka.trim()) return null;
    const duzenli = plakaDuzenle(this.plaka);
    return duzenli
      ? { gecerli: true, metin: `Kaydedilecek plaka: ${duzenli}` }
      : { gecerli: false, metin: 'Geçersiz plaka. Örnek: 06 ABC 123 (il kodu 01–81 + 1-3 harf + 2-4 rakam)' };
  }

  // 2+1 düzende her sırada 3 koltuk var; sayı 3'ün katı olmalı (backend de kontrol ediyor)
  sayiUyarisi(): string | null {
    const n = this.koltukSayisi;
    if (n == null) return null;
    if (n < 9 || n > 60) return 'Koltuk sayısı 9 ile 60 arasında olmalı';
    if (this.koltukDuzeni === '2+1' && n % 3 !== 0) return "2+1 düzende koltuk sayısı 3'ün katı olmalı";
    return null;
  }

  sayiOzeti(): string {
    const n = this.koltukSayisi ?? 0;
    if (this.koltukDuzeni === '2+1') {
      const sira = Math.floor(n / 3);
      return `${sira} sıra · ${sira} tekli + ${sira * 2} çiftli koltuk`;
    }
    const tamSira = Math.floor(n / 4);
    const kalan = n % 4;
    return `${tamSira} sıra${kalan ? ` + ${kalan} koltuklu son sıra` : ''} · hepsi çiftli`;
  }

  ekle(form: NgForm) {
    this.mesajlariKapat();
    this.gonderiliyor.set(true);
    this.api
      .otobusEkle({
        plaka: this.plaka,
        model: this.model,
        koltukDuzeni: this.koltukDuzeni,
        koltukSayisi: this.koltukSayisi!,
      })
      .subscribe({
        next: (otobus) => {
          this.basari.set(`${otobus.plaka} eklendi, ${otobus.koltukSayisi} koltuk oluşturuldu`);
          this.gonderiliyor.set(false);
          form.resetForm({ koltukDuzeni: '2+1', koltukSayisi: ONERILEN_SAYI['2+1'] });
          this.plaka = '';
          this.model = '';
          this.koltukDuzeni = '2+1';
          this.koltukSayisi = ONERILEN_SAYI['2+1'];
          this.yukle();
          this.koltuklariGoster(otobus);
        },
        error: (err) => {
          this.hata.set(hataMesaji(err));
          this.gonderiliyor.set(false);
        },
      });
  }

  koltuklariGoster(otobus: Otobus) {
    if (this.secili()?.otobusId === otobus.otobusId) {
      this.secili.set(null); // aynı satıra tekrar tıklanınca plan kapanır
      return;
    }
    this.secili.set(otobus);
    this.koltuklar.set([]);
    this.api.koltuklar(otobus.otobusId).subscribe({
      next: (liste) => this.koltuklar.set(liste),
      error: (err) => this.hata.set(hataMesaji(err)),
    });
  }

  async sil(otobus: Otobus) {
    if (!(await this.onay.sor(`${otobus.plaka} plakalı otobüs ve koltukları silinsin mi?`))) return;
    this.mesajlariKapat();
    this.api.otobusSil(otobus.otobusId).subscribe({
      next: () => {
        this.basari.set(`${otobus.plaka} silindi`);
        if (this.secili()?.otobusId === otobus.otobusId) this.secili.set(null);
        this.yukle();
      },
      error: (err) => this.hata.set(hataMesaji(err)),
    });
  }

  mesajlariKapat() {
    this.hata.set(null);
    this.basari.set(null);
  }
}
