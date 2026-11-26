import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API_URL } from './api';

export interface Sehir {
  sehirId: number;
  sehirAdi: string;
}

export interface Terminal {
  terminalId: number;
  sehirId: number;
  sehirAdi: string;
  terminalAdi: string;
}

export interface Sube {
  subeId: number;
  terminalId: number;
  terminalAdi: string;
  sehirAdi: string;
  subeAdi: string;
  telefon: string | null;
}

export type KoltukDuzeni = '2+1' | '2+2';

export interface Otobus {
  otobusId: number;
  plaka: string;
  model: string;
  koltukDuzeni: KoltukDuzeni;
  koltukSayisi: number;
}

export interface Koltuk {
  koltukNo: number;
  koltukTipi: 'TEKLI' | 'CIFTLI';
}

export interface OtobusBilgisi {
  plaka: string;
  model: string;
  koltukDuzeni: KoltukDuzeni;
  koltukSayisi: number;
}

export interface Guzergah {
  guzergahId: number;
  guzergahAdi: string;
  kalkisTerminalId: number;
  kalkisTerminalAdi: string;
  kalkisSehirAdi: string;
  varisTerminalId: number;
  varisTerminalAdi: string;
  varisSehirAdi: string;
  tahminiSure: number; // dakika
  mesafeKm: number;
  seferSayisi: number;
}

export interface GuzergahBilgisi {
  guzergahAdi: string; // boşsa backend "Kalkış şehri - Varış şehri" yazar
  kalkisTerminalId: number;
  varisTerminalId: number;
  tahminiSure: number;
  mesafeKm: number;
}

export interface Personel {
  kullaniciId: number;
  adSoyad: string;
  sicilNo: string;
}

export interface YonetimSeferi {
  seferId: number;
  guzergahId: number;
  guzergahAdi: string;
  otobusId: number;
  plaka: string;
  kalkisZamani: string; // "2026-11-27T08:00:00"
  tahminiVaris: string;
  tabanFiyat: number;
  seferDurumu: 'AKTIF' | 'IPTAL';
  kalkti: boolean;
  muavinId: number;
  muavinAdi: string;
  sofor1Id: number | null;
  sofor1Adi: string | null;
  sofor2Id: number | null;
  sofor2Adi: string | null;
  satilanKoltuk: number;
  toplamKoltuk: number;
}

export interface SeferAtamasi {
  muavinId: number;
  sofor1Id: number;
  sofor2Id: number | null;
}

export interface SeferPlani extends SeferAtamasi {
  guzergahId: number;
  otobusId: number;
  kalkisZamani: string; // "2026-11-27T08:00"
  tabanFiyat: number;
}

export interface SeferIptalSonucu {
  seferId: number;
  iptalEdilenBilet: number;
  iadeEdilenSiparis: number;
}

export type PersonelTipi = 'SOFOR' | 'MUAVIN' | 'GISE_GOREVLISI' | 'YONETICI';

export const PERSONEL_TIPI_ADI: Record<PersonelTipi, string> = {
  SOFOR: 'Şoför',
  MUAVIN: 'Muavin',
  GISE_GOREVLISI: 'Gişe görevlisi',
  YONETICI: 'Yönetici',
};

// Personel yönetimi ekranındaki kayıt; tipe özel alanlar ilgili tip dışında null
export interface PersonelKaydi {
  kullaniciId: number;
  ad: string;
  soyad: string;
  eposta: string;
  telefon: string | null;
  sicilNo: string;
  iseGirisTarihi: string; // "2026-11-26"
  personelTipi: PersonelTipi;
  ehliyetSinifi: string | null;
  srcBelgeNo: string | null;
  subeId: number | null;
  subeAdi: string | null;
  yetkiSeviyesi: number | null;
}

// Güncellemede e-posta, tip ve şifre gönderilmez (değiştirilemez)
export interface PersonelGuncelleme {
  ad: string;
  soyad: string;
  telefon: string;
  iseGirisTarihi: string;
  ehliyetSinifi: string | null;
  srcBelgeNo: string | null;
  subeId: number | null;
  yetkiSeviyesi: number | null;
}

export interface YeniPersonel extends PersonelGuncelleme {
  eposta: string;
  personelTipi: PersonelTipi;
  sifre: string | null;
}

const YONETICI_URL = `${API_URL}/yonetici`;

/*Yönetici modülünün backend çağrıları (TanimController, OtobusController, GuzergahController,
SeferYonetimController, PersonelController).
Token auth.interceptor tarafından eklenir.*/
@Injectable({ providedIn: 'root' })
export class YoneticiService {
  private http = inject(HttpClient);

  // ---- Şehir
  sehirler(): Observable<Sehir[]> {
    return this.http.get<Sehir[]>(`${YONETICI_URL}/sehirler`);
  }
  sehirKaydet(id: number | null, sehirAdi: string): Observable<Sehir> {
    return id === null
      ? this.http.post<Sehir>(`${YONETICI_URL}/sehirler`, { sehirAdi })
      : this.http.put<Sehir>(`${YONETICI_URL}/sehirler/${id}`, { sehirAdi });
  }
  sehirSil(id: number): Observable<void> {
    return this.http.delete<void>(`${YONETICI_URL}/sehirler/${id}`);
  }

  // ---- Terminal
  terminaller(): Observable<Terminal[]> {
    return this.http.get<Terminal[]>(`${YONETICI_URL}/terminaller`);
  }
  terminalKaydet(id: number | null, govde: { sehirId: number; terminalAdi: string }): Observable<Terminal> {
    return id === null
      ? this.http.post<Terminal>(`${YONETICI_URL}/terminaller`, govde)
      : this.http.put<Terminal>(`${YONETICI_URL}/terminaller/${id}`, govde);
  }
  terminalSil(id: number): Observable<void> {
    return this.http.delete<void>(`${YONETICI_URL}/terminaller/${id}`);
  }

  // ---- Şube
  subeler(): Observable<Sube[]> {
    return this.http.get<Sube[]>(`${YONETICI_URL}/subeler`);
  }
  subeKaydet(
    id: number | null,
    govde: { terminalId: number; subeAdi: string; telefon: string },
  ): Observable<Sube> {
    return id === null
      ? this.http.post<Sube>(`${YONETICI_URL}/subeler`, govde)
      : this.http.put<Sube>(`${YONETICI_URL}/subeler/${id}`, govde);
  }
  subeSil(id: number): Observable<void> {
    return this.http.delete<void>(`${YONETICI_URL}/subeler/${id}`);
  }

  // ---- Otobüs
  otobusler(): Observable<Otobus[]> {
    return this.http.get<Otobus[]>(`${YONETICI_URL}/otobusler`);
  }
  otobusEkle(bilgi: OtobusBilgisi): Observable<Otobus> {
    return this.http.post<Otobus>(`${YONETICI_URL}/otobusler`, bilgi);
  }
  koltuklar(otobusId: number): Observable<Koltuk[]> {
    return this.http.get<Koltuk[]>(`${YONETICI_URL}/otobusler/${otobusId}/koltuklar`);
  }
  otobusSil(otobusId: number): Observable<void> {
    return this.http.delete<void>(`${YONETICI_URL}/otobusler/${otobusId}`);
  }

  // ---- Güzergah
  guzergahlar(): Observable<Guzergah[]> {
    return this.http.get<Guzergah[]>(`${YONETICI_URL}/guzergahlar`);
  }
  guzergahKaydet(id: number | null, bilgi: GuzergahBilgisi): Observable<Guzergah> {
    return id === null
      ? this.http.post<Guzergah>(`${YONETICI_URL}/guzergahlar`, bilgi)
      : this.http.put<Guzergah>(`${YONETICI_URL}/guzergahlar/${id}`, bilgi);
  }
  guzergahSil(id: number): Observable<void> {
    return this.http.delete<void>(`${YONETICI_URL}/guzergahlar/${id}`);
  }

  // ---- Sefer
  seferler(tarih: string, guzergahId: number | null): Observable<YonetimSeferi[]> {
    let params = new HttpParams().set('tarih', tarih);
    if (guzergahId !== null) params = params.set('guzergahId', guzergahId);
    return this.http.get<YonetimSeferi[]>(`${YONETICI_URL}/seferler`, { params });
  }
  seferPlanla(plan: SeferPlani): Observable<YonetimSeferi> {
    return this.http.post<YonetimSeferi>(`${YONETICI_URL}/seferler`, plan);
  }
  atamaGuncelle(seferId: number, atama: SeferAtamasi): Observable<YonetimSeferi> {
    return this.http.put<YonetimSeferi>(`${YONETICI_URL}/seferler/${seferId}/atama`, atama);
  }
  seferIptal(seferId: number): Observable<SeferIptalSonucu> {
    return this.http.post<SeferIptalSonucu>(`${YONETICI_URL}/seferler/${seferId}/iptal`, null);
  }

  // ---- Şoför / muavin seçim listeleri
  soforler(): Observable<Personel[]> {
    return this.http.get<Personel[]>(`${YONETICI_URL}/soforler`);
  }
  muavinler(): Observable<Personel[]> {
    return this.http.get<Personel[]>(`${YONETICI_URL}/muavinler`);
  }

  // ---- Personel kaydı
  personeller(): Observable<PersonelKaydi[]> {
    return this.http.get<PersonelKaydi[]>(`${YONETICI_URL}/personel`);
  }
  personelEkle(bilgi: YeniPersonel): Observable<PersonelKaydi> {
    return this.http.post<PersonelKaydi>(`${YONETICI_URL}/personel`, bilgi);
  }
  personelGuncelle(id: number, bilgi: PersonelGuncelleme): Observable<PersonelKaydi> {
    return this.http.put<PersonelKaydi>(`${YONETICI_URL}/personel/${id}`, bilgi);
  }
  personelSifreSifirla(id: number, yeniSifre: string): Observable<void> {
    return this.http.put<void>(`${YONETICI_URL}/personel/${id}/sifre`, { yeniSifre });
  }
  personelSil(id: number): Observable<void> {
    return this.http.delete<void>(`${YONETICI_URL}/personel/${id}`);
  }
}
