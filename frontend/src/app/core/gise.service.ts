import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_URL } from './api';
import { IptalSonucu, Yon } from './bilet.service';

export interface GiseSubesi {
  subeId: number;
  subeAdi: string;
  terminalAdi: string;
  sehirAdi: string;
}

export interface GiseSiparisBileti {
  biletId: number;
  seferId: number;
  guzergahAdi: string;
  kalkisSehri: string;
  varisSehri: string;
  kalkisZamani: string;
  yon: Yon;
  koltukNo: number;
  yolcuAdSoyad: string;
  yolcuTc: string; // maskeli
  biletFiyati: number;
  biletDurumu: 'AKTIF' | 'IPTAL';
  seferDurumu: 'AKTIF' | 'IPTAL';
}

export interface GiseSiparis {
  siparisId: number;
  siparisTarihi: string;
  siparisDurumu: 'AKTIF' | 'IPTAL';
  seyahatTipi: 'TEK_YON' | 'GIDIS_DONUS';
  satisKanali: 'ONLINE' | 'GISE';
  subeAdi: string | null;
  uyeMusteri: boolean;
  odemeTutari: number;
  odemeYontemi: 'KREDI_KARTI' | 'NAKIT';
  odemeDurumu: 'BASARILI' | 'IADE_EDILDI';
  iptalTarihi: string | null;
  iptalSonZamani: string;
  iptalEdilebilir: boolean;
  biletler: GiseSiparisBileti[];
}

export interface SatisSatiri {
  biletId: number;
  siparisId: number;
  siparisTarihi: string;
  guzergahAdi: string;
  kalkisZamani: string;
  koltukNo: number;
  yolcuAdSoyad: string;
  biletFiyati: number;
  odemeYontemi: 'KREDI_KARTI' | 'NAKIT';
  biletDurumu: 'AKTIF' | 'IPTAL';
}

export interface GunlukSatis {
  sube: GiseSubesi;
  tarih: string;
  siparisSayisi: number;
  biletSayisi: number;
  iptalBiletSayisi: number;
  ciro: number;
  nakit: number;
  krediKarti: number;
  satislar: SatisSatiri[];
}

export interface UyeBilgisi {
  musteri_id: number;
  ad_soyad: string;
  tc_kimlik_no: string;
  cinsiyet: 'E' | 'K' | null; // hesapta cinsiyet girilmemişse null
  telefon: string | null;
  eposta: string;
}

export interface GiseSatisIstegi {
  seferId: number;
  odemeYontemi: 'KREDI_KARTI' | 'NAKIT';
  yolcular: {
    koltukNo: number;
    yolcuAdSoyad: string;
    yolcuTc: string;
    cinsiyet: 'E' | 'K';
  }[];
  donusSeferId?: number | null;
  donusYolcular?: {
    koltukNo: number;
    yolcuAdSoyad: string;
    yolcuTc: string;
    cinsiyet: 'E' | 'K';
  }[] | null;
  uyeTc?: string | null;
}

export interface GiseSatisYaniti {
  siparisId: number;
  odemeId: number;
  seferId: number;
  donusSeferId: number | null;
  seyahatTipi: 'TEK_YON' | 'GIDIS_DONUS';
  toplamTutar: number;
  odemeDurumu: string;
  islemZamani: string;
  biletler: {
    biletId: number;
    seferId: number | null;
    yon: string;
    koltukNo: number;
    yolcuAdSoyad: string;
    yolcuTc: string;
    cinsiyet: string;
    biletFiyati: number;
  }[];
}

const GISE_URL = `${API_URL}/gise`;

/*Gişe görevlisi: gişeden bilet satışı, bilet/sipariş numarasıyla iptal ve şubenin günlük satışları (GiseController).
Şube backend'de token'dan bulunur.*/
@Injectable({ providedIn: 'root' })
export class GiseService {
  private http = inject(HttpClient);

  sube(): Observable<GiseSubesi> {
    return this.http.get<GiseSubesi>(`${GISE_URL}/sube`);
  }

  uyeAra(tc: string): Observable<UyeBilgisi> {
    const params = new HttpParams().set('tc', tc.trim());
    return this.http.get<UyeBilgisi>(`${GISE_URL}/uyeler/ara`, { params });
  }

  satis(istek: GiseSatisIstegi): Observable<GiseSatisYaniti> {
    return this.http.post<GiseSatisYaniti>(`${GISE_URL}/satis`, istek);
  }

  siparis(siparisId: number): Observable<GiseSiparis> {
    return this.http.get<GiseSiparis>(`${GISE_URL}/siparisler/${siparisId}`);
  }

  biletinSiparisi(biletId: number): Observable<GiseSiparis> {
    return this.http.get<GiseSiparis>(`${GISE_URL}/biletler/${biletId}/siparis`);
  }

  iptal(siparisId: number): Observable<IptalSonucu> {
    return this.http.post<IptalSonucu>(`${GISE_URL}/siparisler/${siparisId}/iptal`, {});
  }

  // tarih: YYYY-MM-DD, verilmezse bugün
  gunlukSatislar(tarih?: string): Observable<GunlukSatis> {
    const params = tarih ? new HttpParams().set('tarih', tarih) : undefined;
    return this.http.get<GunlukSatis>(`${GISE_URL}/gunluk-satislar`, { params });
  }
}