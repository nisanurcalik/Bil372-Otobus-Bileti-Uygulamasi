import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_URL } from './api';

// Satırlar backend'deki RaporDtolari.java kayıtlarıdır; her biri bir rapor view'ı (V307)

// 29. v_rapor_sefer_doluluk
export interface SeferDoluluk {
  seferId: number;
  guzergahId: number;
  guzergahAdi: string;
  kalkisZamani: string;
  plaka: string;
  seferDurumu: 'AKTIF' | 'IPTAL';
  toplamKoltuk: number;
  satilanKoltuk: number;
  dolulukOrani: number; // yüzde
}

// 30. v_rapor_aylik_ciro
export interface AylikCiro {
  ay: string; // yyyy-MM-01
  siparisSayisi: number;
  biletSayisi: number;
  iptalBiletSayisi: number;
  ciro: number;
  onlineCiro: number;
  giseCiro: number;
  iadeTutari: number;
}

// 31. v_rapor_populer_guzergah
export interface PopulerGuzergah {
  sira: number;
  guzergahId: number;
  guzergahAdi: string;
  kalkisSehri: string;
  varisSehri: string;
  seferSayisi: number;
  satilanBilet: number;
  ciro: number;
  ortalamaDoluluk: number | null;
}

// 32. v_rapor_sube_satis
export interface SubeSatis {
  subeId: number;
  subeAdi: string;
  terminalAdi: string;
  sehirAdi: string;
  siparisSayisi: number;
  biletSayisi: number;
  iptalBiletSayisi: number;
  ciro: number;
  sonSatisTarihi: string | null;
}

// 33. v_rapor_sefer_puan
export interface SeferPuan {
  seferId: number;
  guzergahId: number;
  guzergahAdi: string;
  kalkisZamani: string;
  plaka: string;
  degerlendirmeSayisi: number;
  ortalamaPuan: number;
  enDusukPuan: number;
  enYuksekPuan: number;
  sonDegerlendirmeTarihi: string;
}

const RAPOR_URL = `${API_URL}/yonetici/raporlar`;

/*Yönetici raporları (RaporController). Hesaplar veritabanındaki view'larda yapılır; burada yalnızca filtre gönderilir.*/
@Injectable({ providedIn: 'root' })
export class RaporService {
  private http = inject(HttpClient);

  // Tarihler yyyy-MM-dd; backend aralığı en fazla 1 yıl ve 500 satırla sınırlar
  seferDoluluk(baslangic: string, bitis: string, guzergahId: number | null): Observable<SeferDoluluk[]> {
    let params = new HttpParams().set('baslangic', baslangic).set('bitis', bitis);
    if (guzergahId !== null) params = params.set('guzergahId', guzergahId);
    return this.http.get<SeferDoluluk[]>(`${RAPOR_URL}/sefer-doluluk`, { params });
  }

  aylikCiro(): Observable<AylikCiro[]> {
    return this.http.get<AylikCiro[]>(`${RAPOR_URL}/aylik-ciro`);
  }

  populerGuzergahlar(limit: number): Observable<PopulerGuzergah[]> {
    return this.http.get<PopulerGuzergah[]>(`${RAPOR_URL}/populer-guzergahlar`, {
      params: new HttpParams().set('limit', limit),
    });
  }

  subeSatislari(): Observable<SubeSatis[]> {
    return this.http.get<SubeSatis[]>(`${RAPOR_URL}/sube-satislari`);
  }

  seferPuanlari(guzergahId: number | null, limit: number): Observable<SeferPuan[]> {
    let params = new HttpParams().set('limit', limit);
    if (guzergahId !== null) params = params.set('guzergahId', guzergahId);
    return this.http.get<SeferPuan[]>(`${RAPOR_URL}/sefer-puanlari`, { params });
  }
}
