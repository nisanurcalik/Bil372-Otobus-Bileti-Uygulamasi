import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Observable, forkJoin } from 'rxjs';

import { hataMesaji } from '../../../core/api';
import { OnayService } from '../../../core/onay.service';
import { Guzergah, Terminal, YoneticiService } from '../../../core/yonetici.service';

// 390 → "6 sa 30 dk"
export function sureYazisi(dakika: number | null | undefined): string {
  if (!dakika) return '';
  const sa = Math.floor(dakika / 60);
  const dk = dakika % 60;
  return [sa ? `${sa} sa` : '', dk ? `${dk} dk` : ''].filter(Boolean).join(' ');
}

/*Yönetici: güzergah tanımlama (kalkış terminali → varış terminali, tahmini süre, mesafe).
Ad boş bırakılırsa backend "Kalkış şehri - Varış şehri" adını verir.
Seferi olan güzergahın terminalleri değiştirilemez ve güzergah silinemez (backend 409 döner);
formda da bu durumda terminal seçimleri kilitlenir.*/
@Component({
  selector: 'app-guzergahlar',
  imports: [FormsModule],
  templateUrl: './guzergahlar.html',
  styleUrl: '../yonetim.scss',
})
export class Guzergahlar {
  private api = inject(YoneticiService);
  private onay = inject(OnayService);

  guzergahlar = signal<Guzergah[]>([]);
  terminaller = signal<Terminal[]>([]);

  yukleniyor = signal(true);
  gonderiliyor = signal(false);
  hata = signal<string | null>(null);
  basari = signal<string | null>(null);

  duzenlenen = signal<Guzergah | null>(null);
  terminalKilitli = computed(() => (this.duzenlenen()?.seferSayisi ?? 0) > 0);

  // Form alanları
  guzergahAdi = '';
  kalkisTerminalId: number | null = null;
  varisTerminalId: number | null = null;
  tahminiSure: number | null = null;
  mesafeKm: number | null = null;

  protected sureYazisi = sureYazisi;

  constructor() {
    this.yukle();
  }

  yukle() {
    forkJoin({ guzergahlar: this.api.guzergahlar(), terminaller: this.api.terminaller() }).subscribe({
      next: (veri) => {
        this.guzergahlar.set(veri.guzergahlar);
        this.terminaller.set(veri.terminaller);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  // Ad alanı boşken gösterilen öneri: backend'in vereceği adın aynısı
  varsayilanAd(): string {
    const k = this.terminaller().find((t) => t.terminalId === this.kalkisTerminalId);
    const v = this.terminaller().find((t) => t.terminalId === this.varisTerminalId);
    return k && v ? `${k.sehirAdi} - ${v.sehirAdi}` : 'Boş bırakılırsa şehirlerden oluşturulur';
  }

  ayniTerminal(): boolean {
    return this.kalkisTerminalId !== null && this.kalkisTerminalId === this.varisTerminalId;
  }

  duzenle(g: Guzergah) {
    this.mesajlariKapat();
    this.duzenlenen.set(g);
    this.guzergahAdi = g.guzergahAdi;
    this.kalkisTerminalId = g.kalkisTerminalId;
    this.varisTerminalId = g.varisTerminalId;
    this.tahminiSure = g.tahminiSure;
    this.mesafeKm = g.mesafeKm;
  }

  kaydet(form: NgForm) {
    const g = this.duzenlenen();
    this.calistir(
      this.api.guzergahKaydet(g?.guzergahId ?? null, {
        guzergahAdi: this.guzergahAdi,
        kalkisTerminalId: this.kalkisTerminalId!,
        varisTerminalId: this.varisTerminalId!,
        tahminiSure: this.tahminiSure!,
        mesafeKm: this.mesafeKm!,
      }),
      g === null ? 'Güzergah eklendi' : 'Güzergah güncellendi',
      form,
    );
  }

  vazgec(form: NgForm) {
    form.resetForm();
    this.formuTemizle();
  }

  async sil(g: Guzergah) {
    if (await this.onay.sor(`"${g.guzergahAdi}" güzergahı silinsin mi?`)) {
      this.calistir(this.api.guzergahSil(g.guzergahId), 'Güzergah silindi');
    }
  }

  formuTemizle() {
    this.duzenlenen.set(null);
    this.guzergahAdi = '';
    this.kalkisTerminalId = null;
    this.varisTerminalId = null;
    this.tahminiSure = null;
    this.mesafeKm = null;
  }

  mesajlariKapat() {
    this.hata.set(null);
    this.basari.set(null);
  }

  private calistir(istek: Observable<unknown>, basariMesaji: string, form?: NgForm) {
    this.mesajlariKapat();
    this.gonderiliyor.set(true);
    istek.subscribe({
      next: () => {
        this.basari.set(basariMesaji);
        this.gonderiliyor.set(false);
        form?.resetForm();
        this.formuTemizle();
        this.yukle();
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.gonderiliyor.set(false);
      },
    });
  }
}
