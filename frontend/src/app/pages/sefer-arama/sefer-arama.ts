import { Component, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';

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

export interface SeferKoltuk {
  koltukNo: number;
  koltukTipi: string;
  koltukDuzeni: string;
  dolu: boolean;
  cinsiyet: string | null;
}

export interface YolcuBilgisi {
  koltukNo: number;
  yolcuAdSoyad: string;
  yolcuTc: string;
  cinsiyet: 'E' | 'K' | '';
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

  sehirler = signal<Sehir[]>([]);
  kalkisSehirId = signal<number | null>(null);
  varisSehirId = signal<number | null>(null);
  tarih = signal<string>(new Date().toISOString().split('T')[0]);

  seferler = signal<Sefer[]>([]);
  aramaYapildi = signal<boolean>(false);
  yukleniyor = signal<boolean>(false);

  // Koltuk seçimi ve yolcu formu state'leri
  seciliSeferId = signal<number | null>(null);
  koltuklar = signal<SeferKoltuk[]>([]);
  koltuklarYukleniyor = signal<boolean>(false);
  yolcular = signal<YolcuBilgisi[]>([]);
  formHataMesaji = signal<string | null>(null);
  bilgiMesaji = signal<string | null>(null);

  // Seçili seferin otobüs düzeni ('2+1' veya '2+2')
  aktifKoltukDuzeni = computed(() => {
    const liste = this.koltuklar();
    return liste.length > 0 ? liste[0].koltukDuzeni : '2+1';
  });

  // Koltukları otobüs sıralarına (satırlarına) böler
  koltukSiralari = computed(() => {
    const liste = this.koltuklar();
    const duzen = this.aktifKoltukDuzeni();
    const siraBoyutu = duzen === '2+2' ? 4 : 3;
    const siralar: SeferKoltuk[][] = [];

    for (let i = 0; i < liste.length; i += siraBoyutu) {
      siralar.push(liste.slice(i, i + siraBoyutu));
    }
    return siralar;
  });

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
    this.seciliSeferId.set(null);
    this.koltuklar.set([]);
    this.yolcular.set([]);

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

  // "Koltuk Seç" butonuna tıklanınca şemayı açar veya kapatır
  koltukSeciminiAcKapat(seferId: number) {
    if (this.seciliSeferId() === seferId) {
      this.seciliSeferId.set(null);
      this.koltuklar.set([]);
      this.yolcular.set([]);
      this.formHataMesaji.set(null);
      this.bilgiMesaji.set(null);
      return;
    }

    this.seciliSeferId.set(seferId);
    this.koltuklarYukleniyor.set(true);
    this.yolcular.set([]);
    this.formHataMesaji.set(null);
    this.bilgiMesaji.set(null);

    this.http.get<SeferKoltuk[]>(`http://localhost:8080/api/seferler/${seferId}/koltuklar`).subscribe({
      next: (data) => {
        this.koltuklar.set(data);
        this.koltuklarYukleniyor.set(false);
      },
      error: (err) => {
        console.error('Koltuklar yüklenirken hata oluştu:', err);
        this.koltuklarYukleniyor.set(false);
      }
    });
  }

  koltukSeciliMi(koltukNo: number): boolean {
    return this.yolcular().some(y => y.koltukNo === koltukNo);
  }

  // Koltuğa tıklanınca seçim listesine ekler/çıkarır ve yolcu formunu günceller
  koltukTikla(koltuk: SeferKoltuk) {
    if (koltuk.dolu) return;

    this.formHataMesaji.set(null);
    this.bilgiMesaji.set(null);
    const mevcut = this.yolcular();
    const varMi = mevcut.some(y => y.koltukNo === koltuk.koltukNo);

    if (varMi) {
      this.yolcular.set(mevcut.filter(y => y.koltukNo !== koltuk.koltukNo));
    } else {
      if (mevcut.length >= 4) {
        this.formHataMesaji.set('Tek seferde en fazla 4 koltuk seçebilirsiniz.');
        return;
      }
      const yeniListe = [...mevcut, {
        koltukNo: koltuk.koltukNo,
        yolcuAdSoyad: '',
        yolcuTc: '',
        cinsiyet: '' as const
      }].sort((a, b) => a.koltukNo - b.koltukNo);

      this.yolcular.set(yeniListe);
    }
  }

  yolcuGuncelle(koltukNo: number, alan: keyof YolcuBilgisi, deger: string) {
    this.yolcular.update(liste =>
      liste.map(y => y.koltukNo === koltukNo ? { ...y, [alan]: deger } : y)
    );
  }

  toplamTutarHesapla(tabanFiyat: number): number {
    return this.yolcular().length * tabanFiyat;
  }

  // Yolcu formlarını doğrular ve 4. hafta ödeme adımına hazırlar
  devamEt(sefer: Sefer) {
    this.formHataMesaji.set(null);
    this.bilgiMesaji.set(null);
    const liste = this.yolcular();

    if (liste.length === 0) {
      this.formHataMesaji.set('Lütfen en az bir koltuk seçiniz.');
      return;
    }

    for (const yolcu of liste) {
      if (!yolcu.yolcuAdSoyad.trim() || yolcu.yolcuAdSoyad.trim().length < 3) {
        this.formHataMesaji.set(`${yolcu.koltukNo} numaralı koltuk için geçerli bir Ad Soyad giriniz.`);
        return;
      }
      if (!/^[0-9]{11}$/.test(yolcu.yolcuTc.trim())) {
        this.formHataMesaji.set(`${yolcu.koltukNo} numaralı koltuk için 11 haneli T.C. Kimlik Numarası giriniz.`);
        return;
      }
      if (yolcu.cinsiyet !== 'E' && yolcu.cinsiyet !== 'K') {
        this.formHataMesaji.set(`${yolcu.koltukNo} numaralı koltuk için yolcu cinsiyeti seçiniz.`);
        return;
      }
    }

    const toplam = this.toplamTutarHesapla(sefer.tabanFiyat);
    this.bilgiMesaji.set(
      `✅ ${liste.length} koltuk (${liste.map(y => y.koltukNo).join(', ')}) ve yolcu bilgileri doğrulandı. Toplam Tutar: ${toplam} TL — Ödeme ekranına aktarılmaya hazır!`
    );
  }
}