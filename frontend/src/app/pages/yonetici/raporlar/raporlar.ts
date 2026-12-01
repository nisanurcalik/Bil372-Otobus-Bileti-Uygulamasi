import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';

import { hataMesaji } from '../../../core/api';
import {
  AylikCiro,
  PopulerGuzergah,
  RaporService,
  SeferDoluluk,
  SeferPuan,
  SubeSatis,
} from '../../../core/rapor.service';
import { Guzergah, YoneticiService } from '../../../core/yonetici.service';
import { TlPipe } from '../../musteri/tl.pipe';

export type RaporSekmesi = 'doluluk' | 'ciro' | 'populer' | 'sube' | 'puan';

export const SEKMELER: { id: RaporSekmesi; etiket: string }[] = [
  { id: 'doluluk', etiket: 'Sefer doluluk' },
  { id: 'ciro', etiket: 'Aylık ciro' },
  { id: 'populer', etiket: 'Popüler güzergahlar' },
  { id: 'sube', etiket: 'Şube satışları' },
  { id: 'puan', etiket: 'Sefer puanları' },
];

// Bugünden gün farkı kadar sonraki tarih, "yyyy-MM-dd" (yerel saat; toISOString UTC'ye çevirdiği için kullanılmaz)
export function tarihYaz(gunFarki = 0): string {
  const d = new Date();
  d.setDate(d.getDate() + gunFarki);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

const AYLAR = ['Ocak', 'Şubat', 'Mart', 'Nisan', 'Mayıs', 'Haziran', 'Temmuz', 'Ağustos', 'Eylül', 'Ekim', 'Kasım', 'Aralık'];

// "2026-11-01" → "Kasım 2026"
export function ayAdi(ay: string): string {
  const [yil, a] = ay.split('-');
  return `${AYLAR[Number(a) - 1]} ${yil}`;
}

// En büyük değere göre yüzde genişlik (çubuk grafikler); en büyük 0 ise 0
export function oran(deger: number, enBuyuk: number): number {
  return enBuyuk > 0 ? Math.round((deger / enBuyuk) * 1000) / 10 : 0;
}

/*Yönetici: raporlar (kapsam 29–33). Her sekme bir rapor view'ını gösterir (V307, RaporController).
Sekmenin verisi ilk açıldığında yüklenir; filtre değişince yeniden istenir.
Grafikler ek kütüphane olmadan CSS çubuklarıyla çizilir.
Satış kuralları bütün raporlarda aynı: satılan = aktif bilet, ciro = aktif biletlerin fiyat toplamı (iadeler düşülmüş),
iade = iptal edilen biletlerin toplamı.*/
@Component({
  selector: 'app-raporlar',
  imports: [DatePipe, DecimalPipe, FormsModule, TlPipe],
  templateUrl: './raporlar.html',
  styleUrls: ['../yonetim.scss', './raporlar.scss'],
})
export class Raporlar {
  private api = inject(RaporService);
  private yonetici = inject(YoneticiService);

  protected readonly SEKMELER = SEKMELER;
  protected readonly ayAdi = ayAdi;
  protected readonly oran = oran;
  protected readonly YILDIZLAR = [1, 2, 3, 4, 5];
  protected readonly EN_FAZLA_SATIR = 500;

  sekme = signal<RaporSekmesi>('doluluk');
  yukleniyor = signal(false);
  hata = signal<string | null>(null);

  guzergahlar = signal<Guzergah[]>([]);

  // ---- 29. Doluluk
  // Varsayılan: dün (tamamlanmış gün). Günde ~450 sefer olduğu için tek gün 500 satır sınırına sığar.
  dolulukBaslangic = tarihYaz(-1);
  dolulukBitis = tarihYaz(-1);
  dolulukGuzergah: number | null = null;
  dolulukSirasi: 'tarih' | 'oran' = 'tarih';
  doluluk = signal<SeferDoluluk[] | null>(null);
  dolulukGosterilen = computed(() => {
    const liste = [...(this.doluluk() ?? [])];
    return this.dolulukSiralaOran() ? liste.sort((a, b) => b.dolulukOrani - a.dolulukOrani) : liste;
  });
  private dolulukSiralaOran = signal(false);
  dolulukOzet = computed(() => {
    const aktif = (this.doluluk() ?? []).filter((s) => s.seferDurumu === 'AKTIF');
    const koltuk = aktif.reduce((t, s) => t + s.toplamKoltuk, 0);
    const satilan = aktif.reduce((t, s) => t + s.satilanKoltuk, 0);
    return {
      seferSayisi: aktif.length,
      iptalSefer: (this.doluluk() ?? []).length - aktif.length,
      satilan,
      ortalama: aktif.length ? aktif.reduce((t, s) => t + s.dolulukOrani, 0) / aktif.length : 0,
      genel: koltuk ? (100 * satilan) / koltuk : 0,
    };
  });

  // ---- 30. Aylık ciro
  ciro = signal<AylikCiro[] | null>(null);
  ciroEnBuyuk = computed(() => Math.max(0, ...(this.ciro() ?? []).map((a) => a.ciro)));
  ciroToplam = computed(() => {
    const l = this.ciro() ?? [];
    return {
      ciro: l.reduce((t, a) => t + a.ciro, 0),
      bilet: l.reduce((t, a) => t + a.biletSayisi, 0),
      iade: l.reduce((t, a) => t + a.iadeTutari, 0),
    };
  });

  // ---- 31. Popüler güzergahlar
  populerLimit = 10;
  populer = signal<PopulerGuzergah[] | null>(null);
  populerEnBuyuk = computed(() => Math.max(0, ...(this.populer() ?? []).map((g) => g.satilanBilet)));

  // ---- 32. Şube satışları
  sube = signal<SubeSatis[] | null>(null);
  subeEnBuyuk = computed(() => Math.max(0, ...(this.sube() ?? []).map((s) => s.ciro)));
  subeToplam = computed(() => {
    const l = this.sube() ?? [];
    return {
      siparis: l.reduce((t, s) => t + s.siparisSayisi, 0),
      bilet: l.reduce((t, s) => t + s.biletSayisi, 0),
      iptal: l.reduce((t, s) => t + s.iptalBiletSayisi, 0),
      ciro: l.reduce((t, s) => t + s.ciro, 0),
    };
  });

  // ---- 33. Sefer puanları
  puanGuzergah: number | null = null;
  puanLimit = 50;
  puan = signal<SeferPuan[] | null>(null);

  constructor() {
    this.yonetici.guzergahlar().subscribe({
      next: (l) => this.guzergahlar.set([...l].sort((a, b) => a.guzergahAdi.localeCompare(b.guzergahAdi, 'tr'))),
      error: () => this.guzergahlar.set([]), // filtre listesi gelmezse raporlar yine de çalışır
    });
    this.sekmeSec('doluluk');
  }

  sekmeSec(sekme: RaporSekmesi) {
    this.sekme.set(sekme);
    this.hata.set(null);
    // Daha önce yüklenmiş sekme yeniden istenmez; filtre "Göster" ile yenilenir
    const yuklu = { doluluk: this.doluluk, ciro: this.ciro, populer: this.populer, sube: this.sube, puan: this.puan }[sekme]();
    if (yuklu === null) this.yenile();
  }

  yenile() {
    switch (this.sekme()) {
      case 'doluluk':
        if (!this.dolulukBaslangic || !this.dolulukBitis) return;
        this.dolulukSiralaOran.set(this.dolulukSirasi === 'oran');
        return this.yukle(this.api.seferDoluluk(this.dolulukBaslangic, this.dolulukBitis, this.dolulukGuzergah), this.doluluk);
      case 'ciro':
        return this.yukle(this.api.aylikCiro(), this.ciro);
      case 'populer':
        return this.yukle(this.api.populerGuzergahlar(this.populerLimit), this.populer);
      case 'sube':
        return this.yukle(this.api.subeSatislari(), this.sube);
      case 'puan':
        return this.yukle(this.api.seferPuanlari(this.puanGuzergah, this.puanLimit), this.puan);
    }
  }

  // Doluluk listesinin sırası sunucuya gitmeden değişir
  dolulukSirala() {
    this.dolulukSiralaOran.set(this.dolulukSirasi === 'oran');
  }

  dolulukSinifi(oranYuzde: number): string {
    return oranYuzde >= 70 ? 'yuksek' : oranYuzde >= 30 ? 'orta' : 'dusuk';
  }

  private yukle<T>(istek: Observable<T[]>, hedef: ReturnType<typeof signal<T[] | null>>) {
    this.yukleniyor.set(true);
    this.hata.set(null);
    istek.subscribe({
      next: (veri) => {
        hedef.set(veri);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }
}
