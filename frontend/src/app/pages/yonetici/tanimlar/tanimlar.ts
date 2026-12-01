import { Component, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Observable, forkJoin } from 'rxjs';

import { hataMesaji } from '../../../core/api';
import { OnayService } from '../../../core/onay.service';
import { TelefonDirective, telefonFormatla, telefonTemizle } from '../../../core/telefon';
import { Sehir, Sube, Terminal, YoneticiService } from '../../../core/yonetici.service';

type Sekme = 'sehir' | 'terminal' | 'sube';

/*Yönetici: şehir, terminal ve şube tanımları (sehir 1─N terminal 1─N sube).
Her sekmede tablo + ekleme/düzenleme formu var. Bir kayıt değişince üç liste birlikte
yeniden yüklenir; örneğin şehir adı değişince terminal ve şube tablolarındaki ad da güncellenir.
Bağlı kaydı olan bir satır silinmek istenirse backend'in 409 mesajı gösterilir.*/
@Component({
  selector: 'app-tanimlar',
  imports: [FormsModule, TelefonDirective],
  templateUrl: './tanimlar.html',
  styleUrl: '../yonetim.scss',
})
export class Tanimlar {
  private api = inject(YoneticiService);
  private onay = inject(OnayService);

  sekme = signal<Sekme>('sehir');
  sehirler = signal<Sehir[]>([]);
  terminaller = signal<Terminal[]>([]);
  subeler = signal<Sube[]>([]);

  yukleniyor = signal(true);
  gonderiliyor = signal(false);
  hata = signal<string | null>(null);
  basari = signal<string | null>(null);

  // Düzenlenen kaydın id'si; null ise form "ekleme" modundadır
  duzenlenenId = signal<number | null>(null);

  // Form alanları
  sehirAdi = '';
  terminalSehirId: number | null = null;
  terminalAdi = '';
  subeTerminalId: number | null = null;
  subeAdi = '';
  subeTelefon = '';

  constructor() {
    this.yukle();
  }

  yukle() {
    forkJoin({
      sehirler: this.api.sehirler(),
      terminaller: this.api.terminaller(),
      subeler: this.api.subeler(),
    }).subscribe({
      next: (veri) => {
        this.sehirler.set(veri.sehirler);
        this.terminaller.set(veri.terminaller);
        this.subeler.set(veri.subeler);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  sekmeSec(sekme: Sekme) {
    this.sekme.set(sekme);
    this.formuTemizle();
    this.mesajlariKapat();
  }

  // ---- Düzenleme: satırdaki değerler forma taşınır
  sehirDuzenle(s: Sehir) {
    this.duzenlenenId.set(s.sehirId);
    this.sehirAdi = s.sehirAdi;
  }

  terminalDuzenle(t: Terminal) {
    this.duzenlenenId.set(t.terminalId);
    this.terminalSehirId = t.sehirId;
    this.terminalAdi = t.terminalAdi;
  }

  subeDuzenle(s: Sube) {
    this.duzenlenenId.set(s.subeId);
    this.subeTerminalId = s.terminalId;
    this.subeAdi = s.subeAdi;
    this.subeTelefon = telefonFormatla(s.telefon);
  }

  // ---- Kaydet (ekle ya da güncelle)
  kaydet(form: NgForm) {
    const id = this.duzenlenenId();
    const islem = id === null ? 'eklendi' : 'güncellendi';

    switch (this.sekme()) {
      case 'sehir':
        this.calistir(this.api.sehirKaydet(id, this.sehirAdi), `Şehir ${islem}`, form);
        break;
      case 'terminal':
        this.calistir(
          this.api.terminalKaydet(id, { sehirId: this.terminalSehirId!, terminalAdi: this.terminalAdi }),
          `Terminal ${islem}`,
          form,
        );
        break;
      case 'sube':
        this.calistir(
          this.api.subeKaydet(id, {
            terminalId: this.subeTerminalId!,
            subeAdi: this.subeAdi,
            telefon: telefonTemizle(this.subeTelefon),
          }),
          `Şube ${islem}`,
          form,
        );
        break;
    }
  }

  vazgec(form: NgForm) {
    form.resetForm();
    this.formuTemizle();
  }

  // ---- Sil
  async sehirSil(s: Sehir) {
    if (await this.onay.sor(`"${s.sehirAdi}" şehri silinsin mi?`)) {
      this.calistir(this.api.sehirSil(s.sehirId), 'Şehir silindi');
    }
  }

  async terminalSil(t: Terminal) {
    if (await this.onay.sor(`"${t.terminalAdi}" terminali silinsin mi?`)) {
      this.calistir(this.api.terminalSil(t.terminalId), 'Terminal silindi');
    }
  }

  async subeSil(s: Sube) {
    if (await this.onay.sor(`"${s.subeAdi}" şubesi silinsin mi?`)) {
      this.calistir(this.api.subeSil(s.subeId), 'Şube silindi');
    }
  }

  formuTemizle() {
    this.duzenlenenId.set(null);
    this.sehirAdi = '';
    this.terminalSehirId = null;
    this.terminalAdi = '';
    this.subeTerminalId = null;
    this.subeAdi = '';
    this.subeTelefon = '';
  }

  mesajlariKapat() {
    this.hata.set(null);
    this.basari.set(null);
  }

  // Ortak akış: isteği gönder, başarılıysa mesaj göster + formu temizle + listeleri yenile
  // form verilirse "dokunuldu" durumu da sıfırlanır (boş alanlar kırmızı görünmesin)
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
