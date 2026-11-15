import { HttpClient } from '@angular/common/http';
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

const YONETICI_URL = `${API_URL}/yonetici`;

/*Yönetici modülünün backend çağrıları (TanimController, OtobusController).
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
}
