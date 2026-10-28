import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';

import { hataMesaji } from '../../core/api';
import { AuthService } from '../../core/auth.service';

@Component({
  selector: 'app-giris',
  imports: [FormsModule, RouterLink],
  templateUrl: './giris.html',
  styleUrl: '../auth-form.scss',
})
export class Giris {
  private auth = inject(AuthService);
  private router = inject(Router);

  eposta = '';
  sifre = '';
  hata = signal<string | null>(null);
  gonderiliyor = signal(false);

  girisYap() {
    this.hata.set(null);
    this.gonderiliyor.set(true);

    this.auth.giris(this.eposta, this.sifre).subscribe({
      next: () => this.router.navigateByUrl(this.auth.anaSayfa()),
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.gonderiliyor.set(false);
      },
    });
  }
}
