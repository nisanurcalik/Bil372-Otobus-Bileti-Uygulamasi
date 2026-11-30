import { Component, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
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

export interface KesilenBiletOzeti {
  biletId: number;
  koltukNo: number;
  yolcuAdSoyad: string;
  yolcuTc: string;
  cinsiyet: string;
  biletFiyati: number;
}

export interface SatinAlmaResponse {
  siparisId: number;
  odemeId: number;
  seferId: number;
  toplamTutar: number;
  odemeDurumu: string;
  islemZamani: string;
  biletler: KesilenBiletOzeti[];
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
  // Bugünün tarihi yerel saate göre (toISOString UTC verir; gece 00-03 arası bir önceki günü gösterirdi)
  readonly bugun = new Date().toLocaleDateString('en-CA');
  tarih = signal<string>(this.bugun);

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

  // 4. Hafta: Ödeme ve Satın Alma Transaction state'leri
  odemeAdimiAcik = signal<boolean>(false);
  odemeYontemi = signal<string>('KREDI_KARTI');
  kartSahibi = signal<string>('');
  kartNo = signal<string>('');
  sonKullanma = signal<string>('');
  cvv = signal<string>('');
  satinAlmaYukleniyor = signal<boolean>(false);
  kesilenSiparis = signal<SatinAlmaResponse | null>(null);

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
    this.odemeAdimiAcik.set(false);
    this.kesilenSiparis.set(null);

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
      this.odemeAdimiAcik.set(false);
      this.kesilenSiparis.set(null);
      return;
    }

    this.seciliSeferId.set(seferId);
    this.yolcular.set([]);
    this.formHataMesaji.set(null);
    this.bilgiMesaji.set(null);
    this.odemeAdimiAcik.set(false);
    this.kesilenSiparis.set(null);
    this.koltuklariYukle(seferId);
  }

  koltuklariYukle(seferId: number) {
    this.koltuklarYukleniyor.set(true);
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
    if (koltuk.dolu || this.kesilenSiparis()) return;

    this.formHataMesaji.set(null);
    this.bilgiMesaji.set(null);
    this.odemeAdimiAcik.set(false);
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

  // Yolcu formlarını doğrular ve ödeme ekranını açar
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

    this.odemeAdimiAcik.set(true);
  }

  kartNoGuncelle(deger: string) {
    const rakamlar = deger.replace(/\D/g, '').slice(0, 16);
    const formatli = rakamlar.replace(/(.{4})/g, '$1 ').trim();
    this.kartNo.set(formatli);
  }

  sonKullanmaGuncelle(deger: string) {
    const onceki = this.sonKullanma();
    if (onceki.endsWith('/') && deger.length < onceki.length) {
      this.sonKullanma.set(deger.replace(/\D/g, ''));
      return;
    }

    const rakamlar = deger.replace(/\D/g, '').slice(0, 4);
    if (rakamlar.length >= 2) {
      const ay = rakamlar.slice(0, 2);
      const yil = rakamlar.slice(2, 4);
      this.sonKullanma.set(`${ay}/${yil}`);
    } else {
      this.sonKullanma.set(rakamlar);
    }
  }

  cvvGuncelle(deger: string) {
    this.cvv.set(deger.replace(/\D/g, '').slice(0, 3));
  }

  // Backend'e tek transaction'lı satın alma isteği atar (Sipariş + Bilet + Ödeme)
  satinAlmayiTamamla(sefer: Sefer) {
    this.formHataMesaji.set(null);

    if (this.odemeYontemi() === 'KREDI_KARTI') {
      if (this.kartSahibi().trim().length < 3) {
        this.formHataMesaji.set('Kart üzerindeki Ad Soyad bilgisini giriniz.');
        return;
      }
      const temizKartNo = this.kartNo().replace(/\s+/g, '');
      if (!/^[0-9]{16}$/.test(temizKartNo)) {
        this.formHataMesaji.set('Kart numarası 16 haneli rakam olmalıdır.');
        return;
      }
      if (!/^(0[1-9]|1[0-2])\/[0-9]{2}$/.test(this.sonKullanma().trim())) {
        this.formHataMesaji.set('Son kullanma tarihini AA/YY formatında giriniz (Örn: 09/30).');
        return;
      }
      if (!/^[0-9]{3}$/.test(this.cvv().trim())) {
        this.formHataMesaji.set('CVV kodu 3 haneli rakam olmalıdır.');
        return;
      }
    }

    const payload = {
      seferId: sefer.seferId,
      odemeYontemi: this.odemeYontemi(),
      yolcular: this.yolcular().map(y => ({
        koltukNo: y.koltukNo,
        yolcuAdSoyad: y.yolcuAdSoyad.trim(),
        yolcuTc: y.yolcuTc.trim(),
        cinsiyet: y.cinsiyet
      }))
    };

    this.satinAlmaYukleniyor.set(true);

    this.http.post<SatinAlmaResponse>('http://localhost:8080/api/musteri/satin-al', payload).subscribe({
      next: (yanit) => {
        this.satinAlmaYukleniyor.set(false);
        this.kesilenSiparis.set(yanit);
        this.odemeAdimiAcik.set(false);
        const satilanAdet = yanit.biletler.length;
        this.yolcular.set([]);

        // Otobüs koltuk şemasını ve kalan boş koltuk sayısını canlı güncelle
        this.koltuklariYukle(sefer.seferId);
        this.seferler.update(liste =>
          liste.map(s =>
            s.seferId === sefer.seferId
              ? { ...s, bosKoltukSayisi: Math.max(0, s.bosKoltukSayisi - satilanAdet) }
              : s
          )
        );
      },
      error: (err: HttpErrorResponse) => {
        this.satinAlmaYukleniyor.set(false);
        const mesaj = err.error?.message || 'Satın alma işlemi sırasında hata oluştu, işlem geri alındı (Rollback).';
        this.formHataMesaji.set(mesaj);

        // Çift satış engeli (409 Conflict) durumunda koltuk şemasını güncel hale getir
        if (err.status === 409) {
          this.koltuklariYukle(sefer.seferId);
        }
      }
    });
  }
}