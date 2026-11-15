import { Component, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';

// 1. Şehir kalıbını ekledik (veritabanından gelen ID ve isim için)
interface Sehir {
  sehirId: number;
  sehirAdi: string;
}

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

  // Şehirleri tutacak dinamik liste
  sehirler = signal<Sehir[]>([]);
  kalkisSehirId = signal<number | null>(null);
  varisSehirId = signal<number | null>(null);
  tarih = signal<string>(new Date().toISOString().split('T')[0]); // Bugünün tarihi

  seferler = signal<Sefer[]>([]);
  aramaYapildi = signal<boolean>(false);
  yukleniyor = signal<boolean>(false);

  // Sayfa açılır açılmaz backend'den şehirleri çeker
  constructor() {
    this.sehirleriYukle();
  }

  sehirleriYukle() {
    this.http.get<Sehir[]>('http://localhost:8080/api/seferler/sehirler').subscribe({
      next: (data) => {
        this.sehirler.set(data);
        if (data.length >= 2) {
          this.kalkisSehirId.set(data[0].sehirId);
          this.varisSehirId.set(data[1].sehirId);
        }
      },
      error: (err) => {
        console.error('Şehirler yüklenirken hata oluştu:', err);
      }
    });
  }

  seferAra() {
    const kalkis = this.kalkisSehirId();
    const varis = this.varisSehirId();
    const tarihDegeri = this.tarih();

    if (!kalkis || !varis || !tarihDegeri) {
      alert('Lütfen kalkış şehri, varış şehri ve tarih seçiniz.');
      return;
    }

    this.yukleniyor.set(true);
    this.aramaYapildi.set(true);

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