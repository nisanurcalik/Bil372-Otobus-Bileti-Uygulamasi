import { Component, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';

import { hataMesaji } from '../../core/api';
import { AuthService } from '../../core/auth.service';

/*Profil: üç modülde (müşteri, gişe, yönetici) ortak sayfa.
Ad, soyad, telefon güncellenir; e-posta değiştirilemez. Şifre değişikliği mevcut şifreyle doğrulanır.
Kimlik token'dan alındığı için istekte kullanıcı id'si yoktur.*/
@Component({
  selector: 'app-profil',
  imports: [FormsModule],
  templateUrl: './profil.html',
  styleUrl: '../yonetici/yonetim.scss',
})
export class Profil {
  protected auth = inject(AuthService);

  // Bilgiler formu
  ad = '';
  soyad = '';
  telefon = '';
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
  }

  bilgileriDoldur() {
    const k = this.auth.kullanici();
    this.ad = k?.ad ?? '';
    this.soyad = k?.soyad ?? '';
    this.telefon = k?.telefon ?? '';
  }

  bilgileriKaydet() {
    this.bilgiHata.set(null);
    this.bilgiBasari.set(null);
    this.bilgiGonderiliyor.set(true);
    this.auth.profilGuncelle({ ad: this.ad, soyad: this.soyad, telefon: this.telefon }).subscribe({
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
