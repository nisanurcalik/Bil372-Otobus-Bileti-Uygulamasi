import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_URL } from './api';

export type BiletDurumu = 'AKTIF' | 'IPTAL';
export type Yon = 'TEK_YON' | 'GIDIS' | 'DONUS';

// Biletlerim listesindeki satır (BiletOzeti.java)
export interface BiletOzeti {
  biletId: number;
  siparisId: number;
  seferId: number;
  guzergahAdi: string;
  kalkisSehri: string;
  kalkisTerminali: string;
  varisSehri: string;
  varisTerminali: string;
  kalkisZamani: string;
  tahminiVarisZamani: string;
  koltukNo: number;
  yolcuAdSoyad: string;
  biletFiyati: number;
  biletDurumu: BiletDurumu;
  seferDurumu: 'AKTIF' | 'IPTAL';
  seyahatTipi: 'TEK_YON' | 'GIDIS_DONUS';
  yon: Yon;
  gecmis: boolean;
}

// Bilet detayı (BiletDetay.java); yolcuTc maskelenmiş gelir
export interface BiletDetay extends BiletOzeti {
  siparisTarihi: string;
  tahminiSureDakika: number;
  mesafeKm: number;
  plaka: string;
  otobusModeli: string;
  koltukDuzeni: '2+1' | '2+2';
  koltukTipi: 'TEKLI' | 'CIFTLI';
  yolcuTc: string;
  cinsiyet: 'E' | 'K';
  satisKanali: 'ONLINE' | 'GISE';
  subeAdi: string | null;
  odemeTutari: number;
  odemeYontemi: 'KREDI_KARTI' | 'NAKIT';
  odemeDurumu: 'BASARILI' | 'IADE_EDILDI';
  // İptal ve iade (Hafta 4)
  iptalTarihi: string | null;
  iadeTarihi: string | null;
  iptalSonZamani: string;
  iptalEdilebilir: boolean;
  // Değerlendirme (Hafta 4)
  degerlendirilebilir: boolean;
  puan: number | null;
  yorum: string | null;
  siparisBiletleri: BiletOzeti[];
}

// Sipariş iptalinin sonucu (IptalSonucu.java)
export interface IptalSonucu {
  siparisId: number;
  iptalEdilenBilet: number;
  iadeTutari: number;
  iptalTarihi: string;
}

export interface Degerlendirme {
  seferId: number;
  puan: number;
  yorum: string | null;
  degerlendirmeTarihi: string;
}

const BILET_URL = `${API_URL}/musteri/biletler`;

/*Müşteri modülü: Biletlerim, bilet detayı, PDF, iptal (BiletController) ve değerlendirme (DegerlendirmeController).
Token auth.interceptor tarafından eklenir; müşteri backend'de token'dan bulunur.*/
@Injectable({ providedIn: 'root' })
export class BiletService {
  private http = inject(HttpClient);

  biletlerim(): Observable<BiletOzeti[]> {
    return this.http.get<BiletOzeti[]>(BILET_URL);
  }

  detay(biletId: number): Observable<BiletDetay> {
    return this.http.get<BiletDetay>(`${BILET_URL}/${biletId}`);
  }

  pdf(biletId: number): Observable<Blob> {
    return this.http.get(`${BILET_URL}/${biletId}/pdf`, { responseType: 'blob' });
  }

  // Biletin siparişi komple iptal edilir (gidiş-dönüşte iki ayak birlikte)
  iptal(biletId: number): Observable<IptalSonucu> {
    return this.http.post<IptalSonucu>(`${BILET_URL}/${biletId}/iptal`, {});
  }

  degerlendir(seferId: number, puan: number, yorum: string): Observable<Degerlendirme> {
    return this.http.put<Degerlendirme>(`${API_URL}/musteri/degerlendirmeler/${seferId}`, { puan, yorum });
  }
}

// Blob'u tarayıcıya dosya olarak indirtir
export function dosyaIndir(blob: Blob, dosyaAdi: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = dosyaAdi;
  a.click();
  URL.revokeObjectURL(url);
}

export const YON_ETIKETI: Record<Yon, string> = {
  TEK_YON: 'Tek yön',
  GIDIS: 'Gidiş',
  DONUS: 'Dönüş',
};
