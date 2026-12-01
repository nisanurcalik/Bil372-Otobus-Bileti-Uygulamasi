import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { Observable, forkJoin } from 'rxjs';

import { hataMesaji } from '../../../core/api';
import { AuthService } from '../../../core/auth.service';
import { OnayService } from '../../../core/onay.service';
import { TelefonDirective, telefonFormatla, telefonTemizle } from '../../../core/telefon';
import {
  PERSONEL_TIPI_ADI,
  PersonelGuncelleme,
  PersonelKaydi,
  PersonelTipi,
  Sube,
  YoneticiService,
} from '../../../core/yonetici.service';

// Bugünün tarihi "yyyy-MM-dd" (yerel saat; toISOString UTC'ye çevirdiği için kullanılmaz)
function bugun(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/*Yönetici: personel kaydı (şoför, muavin, gişe görevlisi, yönetici).
Formdaki tipe özel alanlar seçilen tipe göre değişir. Düzenlemede e-posta ve tip kilitlidir.
Şifre yalnızca sisteme giriş yapabilen tipler (gişe görevlisi, yönetici) için, yalnızca eklemede istenir.
Sicil no backend'de otomatik verilir. Seferi olan personel silinemez (backend 409 döner).

Yetki seviyesi (1 şube yöneticisi, 2 genel yönetici): yönetici hesapları yalnızca daha yüksek seviyedeki yönetici
tarafından eklenir/düzenlenir/silinir; yetkinin yetmediği satırlarda butonlar gösterilmez. Asıl kontrol backend'de
(PersonelService), buradaki yalnızca arayüz kolaylığı. Kendi kaydı Profil sayfasından düzenlenir.*/
@Component({
  selector: 'app-personel',
  imports: [FormsModule, TelefonDirective],
  templateUrl: './personel.html',
  styleUrl: '../yonetim.scss',
})
export class PersonelYonetimi {
  private api = inject(YoneticiService);
  private auth = inject(AuthService);
  private onay = inject(OnayService);

  protected readonly tipler: PersonelTipi[] = ['SOFOR', 'MUAVIN', 'GISE_GOREVLISI', 'YONETICI'];
  protected readonly tipAdi = PERSONEL_TIPI_ADI;
  protected readonly ehliyetSiniflari = ['D1', 'D', 'D1E', 'DE'];
  protected readonly bugun = bugun();

  personeller = signal<PersonelKaydi[]>([]);
  subeler = signal<Sube[]>([]);

  yukleniyor = signal(true);
  gonderiliyor = signal(false);
  hata = signal<string | null>(null);
  basari = signal<string | null>(null);

  // Liste filtresi (null = tümü)
  filtre = signal<PersonelTipi | null>(null);
  gosterilen = computed(() => {
    const f = this.filtre();
    return f === null ? this.personeller() : this.personeller().filter((p) => p.personelTipi === f);
  });

  duzenlenen = signal<PersonelKaydi | null>(null);
  readonly benimId = computed(() => this.auth.kullanici()?.kullaniciId ?? null);

  protected readonly seviyeAdi: Record<number, string> = { 1: 'Şube yöneticisi', 2: 'Genel yönetici' };
  // Kendi seviyem personel listesindeki kendi kaydımdan okunur (liste yüklenene kadar 0)
  readonly benimSeviyem = computed(
    () => this.personeller().find((p) => p.kullaniciId === this.benimId())?.yetkiSeviyesi ?? 0,
  );
  // Yeni/düzenlenen yöneticiye verilebilecek seviyeler: kendi seviyemden düşük olanlar
  readonly verilebilecekSeviyeler = computed(() => [1, 2].filter((s) => s < this.benimSeviyem()));
  // Yönetici ekleyemeyen (şube yöneticisi) formda yönetici tipini görmez
  readonly eklenebilirTipler = computed(() =>
    this.verilebilecekSeviyeler().length > 0 ? this.tipler : this.tipler.filter((t) => t !== 'YONETICI'),
  );

  // Form alanları
  personelTipi: PersonelTipi | null = null;
  ad = '';
  soyad = '';
  eposta = '';
  telefon = '';
  iseGirisTarihi = bugun();
  sifre = '';
  ehliyetSinifi: string | null = null;
  srcBelgeNo = '';
  subeId: number | null = null;
  yetkiSeviyesi: number | null = 1;

  // Şifre sıfırlama (yalnızca gişe görevlisi / yönetici; kendi şifresi Profil'den)
  sifirlanan = signal<PersonelKaydi | null>(null);
  yeniSifre = '';
  yeniSifreTekrar = '';

  constructor() {
    this.yukle();
  }

  // Düzenle / şifre sıfırla / sil: kendi kaydım değil ve yöneticiyse seviyesi benimkinden düşük
  yonetilebilir(p: PersonelKaydi): boolean {
    if (p.kullaniciId === this.benimId()) return false;
    return p.personelTipi !== 'YONETICI' || (p.yetkiSeviyesi ?? 0) < this.benimSeviyem();
  }

  sifreSifirlanabilir(p: PersonelKaydi): boolean {
    return (p.personelTipi === 'GISE_GOREVLISI' || p.personelTipi === 'YONETICI') && this.yonetilebilir(p);
  }

  sifirlamayiAc(p: PersonelKaydi) {
    this.mesajlariKapat();
    this.sifirlanan.set(p);
    this.yeniSifre = '';
    this.yeniSifreTekrar = '';
  }

  sifirlamayiKapat() {
    this.sifirlanan.set(null);
    this.yeniSifre = '';
    this.yeniSifreTekrar = '';
  }

  sifrelerEslesiyor(): boolean {
    return !this.yeniSifreTekrar || this.yeniSifre === this.yeniSifreTekrar;
  }

  sifreSifirla() {
    const p = this.sifirlanan()!;
    this.mesajlariKapat();
    this.gonderiliyor.set(true);
    this.api.personelSifreSifirla(p.kullaniciId, this.yeniSifre).subscribe({
      next: () => {
        this.basari.set(`${p.ad} ${p.soyad} için yeni şifre kaydedildi`);
        this.gonderiliyor.set(false);
        this.sifirlamayiKapat();
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.gonderiliyor.set(false);
      },
    });
  }

  yukle() {
    forkJoin({ personeller: this.api.personeller(), subeler: this.api.subeler() }).subscribe({
      next: (veri) => {
        this.personeller.set(veri.personeller);
        this.subeler.set(veri.subeler);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  sayi(tip: PersonelTipi | null): number {
    return tip === null ? this.personeller().length : this.personeller().filter((p) => p.personelTipi === tip).length;
  }

  // Tabloda tipe özel bilgi sütunu
  ayrinti(p: PersonelKaydi): string {
    switch (p.personelTipi) {
      case 'SOFOR':
        return `Ehliyet ${p.ehliyetSinifi} · SRC ${p.srcBelgeNo}`;
      case 'GISE_GOREVLISI':
        return p.subeAdi ?? '';
      case 'YONETICI':
        return this.seviyeAdi[p.yetkiSeviyesi ?? 0] ?? `Yetki seviyesi ${p.yetkiSeviyesi}`;
      default:
        return '';
    }
  }

  tarihYazisi(tarih: string): string {
    const [y, a, g] = tarih.split('-');
    return `${g}.${a}.${y}`;
  }

  sifreGerekli(): boolean {
    return this.duzenlenen() === null && (this.personelTipi === 'GISE_GOREVLISI' || this.personelTipi === 'YONETICI');
  }

  duzenle(p: PersonelKaydi) {
    this.mesajlariKapat();
    this.duzenlenen.set(p);
    this.personelTipi = p.personelTipi;
    this.ad = p.ad;
    this.soyad = p.soyad;
    this.eposta = p.eposta;
    this.telefon = telefonFormatla(p.telefon);
    this.iseGirisTarihi = p.iseGirisTarihi;
    this.sifre = '';
    this.ehliyetSinifi = p.ehliyetSinifi;
    this.srcBelgeNo = p.srcBelgeNo ?? '';
    this.subeId = p.subeId;
    this.yetkiSeviyesi = p.yetkiSeviyesi ?? 1;
  }

  kaydet(form: NgForm) {
    const tip = this.personelTipi!;
    // Yalnızca seçilen tipin alanları gönderilir; diğerleri null
    const bilgi: PersonelGuncelleme = {
      ad: this.ad,
      soyad: this.soyad,
      telefon: telefonTemizle(this.telefon),
      iseGirisTarihi: this.iseGirisTarihi,
      ehliyetSinifi: tip === 'SOFOR' ? this.ehliyetSinifi : null,
      srcBelgeNo: tip === 'SOFOR' ? this.srcBelgeNo : null,
      subeId: tip === 'GISE_GOREVLISI' ? this.subeId : null,
      yetkiSeviyesi: tip === 'YONETICI' ? this.yetkiSeviyesi : null,
    };

    const p = this.duzenlenen();
    if (p === null) {
      this.calistir(
        this.api.personelEkle({
          ...bilgi,
          eposta: this.eposta,
          personelTipi: tip,
          sifre: this.sifreGerekli() ? this.sifre : null,
        }),
        `${this.tipAdi[tip]} eklendi`,
        form,
      );
    } else {
      this.calistir(this.api.personelGuncelle(p.kullaniciId, bilgi), 'Personel bilgileri güncellendi', form);
    }
  }

  vazgec(form: NgForm) {
    form.resetForm();
    this.formuTemizle();
  }

  async sil(p: PersonelKaydi) {
    const soru = `${this.tipAdi[p.personelTipi]} ${p.ad} ${p.soyad} (${p.sicilNo}) silinsin mi?`;
    if (await this.onay.sor(soru)) {
      if (this.sifirlanan()?.kullaniciId === p.kullaniciId) this.sifirlamayiKapat();
      this.calistir(this.api.personelSil(p.kullaniciId), 'Personel silindi');
    }
  }

  formuTemizle() {
    this.duzenlenen.set(null);
    this.personelTipi = null;
    this.ad = '';
    this.soyad = '';
    this.eposta = '';
    this.telefon = '';
    this.iseGirisTarihi = bugun();
    this.sifre = '';
    this.ehliyetSinifi = null;
    this.srcBelgeNo = '';
    this.subeId = null;
    this.yetkiSeviyesi = 1;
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
        // resetForm alanları null yapar; varsayılanlar ardından formuTemizle ile geri yazılır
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
