import { Component, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';

import { hataMesaji } from '../../core/api';
import { AuthService, ProfilBilgisi } from '../../core/auth.service';
import { TcDirective } from '../../core/tc';
import { TelefonDirective, telefonFormatla, telefonTemizle } from '../../core/telefon';

/*Profil: üç modülde (müşteri, gişe, yönetici) ortak sayfa.
Ad, soyad, telefon güncellenir; e-posta değiştirilemez. Şifre değişikliği mevcut şifreyle doğrulanır.
Müşteride ayrıca cinsiyet güncellenir; T.C. Kimlik No hesapta yoksa bir kez eklenir, kayıtlıysa maskeli gösterilir ve değiştirilemez.
Kimlik token'dan alındığı için istekte kullanıcı id'si yoktur.*/
@Component({
  selector: 'app-profil',
  imports: [FormsModule, TelefonDirective, TcDirective],
  templateUrl: './profil.html',
  styleUrl: '../yonetici/yonetim.scss',
})
export class Profil {
  protected auth = inject(AuthService);

  // Bilgiler formu
  ad = '';
  soyad = '';
  telefon = '';
  cinsiyet: 'E' | 'K' | '' = '';
  yeniTc = ''; // yalnızca hesapta TC yoksa doldurulur
  bilgiGonderiliyor = signal(false);
  bilgiHata = signal<string | null>(null);
  bilgiBasari = signal<string | null>(null);

  // Şifre formu
  mevcutSifre = '';
  yeniSifre = '';
  yeniSifreTekrar = '';
  sifreGonderiliyor = signal(false);
  sifreHata = signal<string | null>(null);
  sifreBasari = signal<string | null>(null);

  constructor() {
    this.bilgileriDoldur();
    // TC/cinsiyet gibi alanlar oturum açıldıktan sonra eklenmiş olabilir; güncel hali sunucudan alınır
    this.auth.bilgileriYenile().subscribe({ next: () => this.bilgileriDoldur(), error: () => {} });
  }

  bilgileriDoldur() {
    const k = this.auth.kullanici();
    this.ad = k?.ad ?? '';
    this.soyad = k?.soyad ?? '';
    this.telefon = telefonFormatla(k?.telefon);
    this.cinsiyet = k?.cinsiyet ?? '';
    this.yeniTc = '';
  }

  musteriMi(): boolean {
    return this.auth.kullanici()?.rol === 'MUSTERI';
  }

  tcKayitli(): boolean {
    return !!this.auth.kullanici()?.tcKimlikNo;
  }

  bilgileriKaydet() {
    this.bilgiHata.set(null);
    this.bilgiBasari.set(null);

    const istek: ProfilBilgisi = { ad: this.ad, soyad: this.soyad, telefon: telefonTemizle(this.telefon) };
    if (this.musteriMi()) {
      istek.cinsiyet = this.cinsiyet;
      if (!this.tcKayitli() && this.yeniTc.trim()) {
        istek.tcKimlikNo = this.yeniTc.trim();
      }
    }

    this.bilgiGonderiliyor.set(true);
    this.auth.profilGuncelle(istek).subscribe({
      next: () => {
        this.bilgiBasari.set('Bilgileriniz güncellendi');
        this.bilgiGonderiliyor.set(false);
        this.bilgileriDoldur(); // backend'in kırptığı (trim) değerler forma yansısın
      },
      error: (err) => {
        this.bilgiHata.set(hataMesaji(err));
        this.bilgiGonderiliyor.set(false);
      },
    });
  }

  sifreleriEslesiyor(): boolean {
    return !this.yeniSifreTekrar || this.yeniSifre === this.yeniSifreTekrar;
  }

  sifreDegistir(form: NgForm) {
    this.sifreHata.set(null);
    this.sifreBasari.set(null);
    this.sifreGonderiliyor.set(true);
    this.auth.sifreDegistir(this.mevcutSifre, this.yeniSifre).subscribe({
      next: () => {
        this.sifreBasari.set('Şifreniz değiştirildi');
        this.sifreGonderiliyor.set(false);
        form.resetForm();
      },
      error: (err) => {
        this.sifreHata.set(hataMesaji(err));
        this.sifreGonderiliyor.set(false);
      },
    });
  }
}
