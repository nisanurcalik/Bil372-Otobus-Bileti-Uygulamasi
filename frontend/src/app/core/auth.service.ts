import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, map, tap } from 'rxjs';

import { API_URL } from './api';

export type Rol = 'MUSTERI' | 'GISE_GOREVLISI' | 'YONETICI';

export interface Kullanici {
  kullaniciId: number;
  ad: string;
  soyad: string;
  eposta: string;
  telefon: string | null;
  rol: Rol;
  tcKimlikNo: string | null; // maskeli (182******90); hesapta TC yoksa null
  cinsiyet: 'E' | 'K' | null;
}

export interface KayitBilgisi {
  ad: string;
  soyad: string;
  eposta: string;
  sifre: string;
  telefon: string;
  tcKimlikNo: string;
  cinsiyet: 'E' | 'K' | '';
}

export interface ProfilBilgisi {
  ad: string;
  soyad: string;
  telefon: string;
  tcKimlikNo?: string; // yalnızca hesapta TC yoksa gönderilir (bir kez eklenir)
  cinsiyet?: 'E' | 'K' | '';
}

interface GirisYaniti {
  token: string;
  kullanici: Kullanici;
}

const TOKEN_ANAHTARI = 'otobus_token';
const KULLANICI_ANAHTARI = 'otobus_kullanici';

// Her rolün giriş sonrası açılan ana sayfası
const ANA_SAYFALAR: Record<Rol, string> = {
  MUSTERI: '/musteri',
  GISE_GOREVLISI: '/gise',
  YONETICI: '/yonetici',
};

/*Oturum bilgisi: JWT ve kullanıcı localStorage'da tutulur, sayfa yenilense de oturum devam eder.
Token'ın süresi dolmuşsa uygulama açılırken oturum kapatılır.*/
@Injectable({ providedIn: 'root' })
export class AuthService {
  private http = inject(HttpClient);
  private router = inject(Router);

  private readonly aktifKullanici = signal<Kullanici | null>(this.kayitliOturumuYukle());
  readonly kullanici = this.aktifKullanici.asReadonly();
  readonly girisYapti = computed(() => this.aktifKullanici() !== null);

  token(): string | null {
    return localStorage.getItem(TOKEN_ANAHTARI);
  }

  giris(eposta: string, sifre: string): Observable<Kullanici> {
    return this.http.post<GirisYaniti>(`${API_URL}/auth/giris`, { eposta, sifre }).pipe(
      tap((yanit) => this.oturumuAc(yanit)),
      map((yanit) => yanit.kullanici),
    );
  }

  kayit(bilgi: KayitBilgisi): Observable<Kullanici> {
    return this.http.post<GirisYaniti>(`${API_URL}/auth/kayit`, bilgi).pipe(
      tap((yanit) => this.oturumuAc(yanit)),
      map((yanit) => yanit.kullanici),
    );
  }

  // Kimlik token'dan alınır; dönen güncel bilgi oturuma yazılır (üst bardaki ad da güncellenir)
  profilGuncelle(bilgi: ProfilBilgisi): Observable<Kullanici> {
    return this.http.put<Kullanici>(`${API_URL}/auth/profil`, bilgi).pipe(
      tap((kullanici) => this.kullaniciyiKaydet(kullanici)),
    );
  }

  // Oturumdaki kullanıcı bilgisini sunucudan tazeler (localStorage'daki kopya eski kalmış olabilir)
  bilgileriYenile(): Observable<Kullanici> {
    return this.http.get<Kullanici>(`${API_URL}/auth/ben`).pipe(
      tap((kullanici) => this.kullaniciyiKaydet(kullanici)),
    );
  }

  private kullaniciyiKaydet(kullanici: Kullanici): void {
    localStorage.setItem(KULLANICI_ANAHTARI, JSON.stringify(kullanici));
    this.aktifKullanici.set(kullanici);
  }

  sifreDegistir(mevcutSifre: string, yeniSifre: string): Observable<void> {
    return this.http.put<void>(`${API_URL}/auth/sifre`, { mevcutSifre, yeniSifre });
  }

  cikis(): void {
    localStorage.removeItem(TOKEN_ANAHTARI);
    localStorage.removeItem(KULLANICI_ANAHTARI);
    this.aktifKullanici.set(null);
    this.router.navigateByUrl('/giris');
  }

  anaSayfa(): string {
    const kullanici = this.aktifKullanici();
    return kullanici ? ANA_SAYFALAR[kullanici.rol] : '/giris';
  }

  private oturumuAc(yanit: GirisYaniti): void {
    localStorage.setItem(TOKEN_ANAHTARI, yanit.token);
    localStorage.setItem(KULLANICI_ANAHTARI, JSON.stringify(yanit.kullanici));
    this.aktifKullanici.set(yanit.kullanici);
  }

  private kayitliOturumuYukle(): Kullanici | null {
    try {
      const token = localStorage.getItem(TOKEN_ANAHTARI);
      const kullanici = localStorage.getItem(KULLANICI_ANAHTARI);
      if (token && kullanici && !tokenSuresiDolmus(token)) {
        return JSON.parse(kullanici) as Kullanici;
      }
    } catch {
      // Bozuk kayıt: aşağıda temizlenir
    }
    localStorage.removeItem(TOKEN_ANAHTARI);
    localStorage.removeItem(KULLANICI_ANAHTARI);
    return null;
  }
}

// JWT'nin payload kısmındaki exp (saniye) alanına bakar; imzayı backend doğrular
function tokenSuresiDolmus(token: string): boolean {
  const payload = token.split('.')[1];
  const json = JSON.parse(atob(payload.replace(/-/g, '+').replace(/_/g, '/')));
  return typeof json.exp !== 'number' || json.exp * 1000 <= Date.now();
}
