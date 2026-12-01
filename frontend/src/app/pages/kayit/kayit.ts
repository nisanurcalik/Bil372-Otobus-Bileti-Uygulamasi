import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';

import { hataMesaji } from '../../core/api';
import { AuthService, KayitBilgisi } from '../../core/auth.service';
import { TcDirective } from '../../core/tc';
import { TelefonDirective, telefonTemizle } from '../../core/telefon';

// Yalnızca müşteri kaydı; personel hesaplarını yönetici açar
@Component({
  selector: 'app-kayit',
  imports: [FormsModule, RouterLink, TelefonDirective, TcDirective],
  templateUrl: './kayit.html',
  styleUrl: '../auth-form.scss',
})
export class Kayit {
  private auth = inject(AuthService);
  private router = inject(Router);

  bilgi: KayitBilgisi = { ad: '', soyad: '', eposta: '', sifre: '', telefon: '', tcKimlikNo: '', cinsiyet: '' };
  sifreTekrar = '';
  hata = signal<string | null>(null);
  gonderiliyor = signal(false);

  kayitOl() {
    if (this.bilgi.sifre !== this.sifreTekrar) {
      this.hata.set('Şifreler eşleşmiyor');
      return;
    }
    this.hata.set(null);
    this.gonderiliyor.set(true);

    this.auth.kayit({ ...this.bilgi, telefon: telefonTemizle(this.bilgi.telefon) }).subscribe({
      next: () => this.router.navigateByUrl(this.auth.anaSayfa()),
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.gonderiliyor.set(false);
      },
    });
  }
}
