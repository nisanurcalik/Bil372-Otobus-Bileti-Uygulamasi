import { Component, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';

interface Sefer {
  seferId: number;
  guzergahAdi: string;
  kalkisTerminali: string;
  varisTerminali: string;
  kalkisZamani: string;
  tabanFiyat: number;
  otobusModeli: string;
  bosKoltukSayisi: number;
  tahminiSureDakika?: number;
}

@Component({
  selector: 'app-sefer-arama',
  standalone: true,
  imports: [CommonModule, FormsModule],
  templateUrl: './sefer-arama.html',
  styleUrl: './sefer-arama.scss'
})
export class SeferArama {
  private http = inject(HttpClient);

  kalkisSehirId = signal<number>(2); // Ankara
  varisSehirId = signal<number>(1);  // İstanbul
  tarih = signal<string>('2026-10-25');

  seferler = signal<Sefer[]>([]);
  aramaYapildi = signal<boolean>(false);
  yukleniyor = signal<boolean>(false);

  seferAra() {
    this.yukleniyor.set(true);
    this.aramaYapildi.set(true);

    const kalkis = Number(this.kalkisSehirId());
    const varis = Number(this.varisSehirId());
    const tarihDegeri = this.tarih();

    const url = `http://localhost:8080/api/seferler/ara?kalkisSehirId=${kalkis}&varisSehirId=${varis}&tarih=${tarihDegeri}`;

    this.http.get<Sefer[]>(url).subscribe({
      next: (data) => {
        this.seferler.set(data);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        console.error('Sefer arama hatası:', err);
        this.yukleniyor.set(false);
      }
    });
  }

  getTahminiVaris(kalkisZamani: string, sureDakika: number = 300): Date {
    const kalkis = new Date(kalkisZamani);
    return new Date(kalkis.getTime() + sureDakika * 60000);
  }
}