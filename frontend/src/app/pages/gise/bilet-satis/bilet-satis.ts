import { CommonModule } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { TcDirective } from '../../../core/tc';

import { API_URL } from '../../../core/api';
import {
  GiseSatisYaniti,
  GiseService,
  GiseSubesi,
  UyeBilgisi,
} from '../../../core/gise.service';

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

interface SeferKoltuk {
  koltukNo: number;
  koltukTipi: string;
  koltukDuzeni: string;
  dolu: boolean;
  cinsiyet: string | null;
}

interface YolcuFormu {
  koltukNo: number;
  yolcuAdSoyad: string;
  yolcuTc: string;
  cinsiyet: 'E' | 'K' | '';
}

@Component({
  selector: 'app-gise-bilet-satis',
  standalone: true,
  imports: [CommonModule, FormsModule, TcDirective],
  templateUrl: './bilet-satis.html',
  styleUrl: '../../sefer-arama/sefer-arama.scss',
})
export class GiseBiletSatis {
  private http = inject(HttpClient);
  private giseService = inject(GiseService);

  sube = signal<GiseSubesi | null>(null);
  subeHata = signal<string | null>(null);

  // Yolcu tipi: Misafir (üye değil, musteri_id = null) veya Kayıtlı Üye
  yolcuTipi = signal<'MISAFIR' | 'UYE'>('MISAFIR');
  uyeAramaTc = signal<string>('');
  bulunanUye = signal<UyeBilgisi | null>(null);
  uyeAramaHata = signal<string | null>(null);
  uyeAraniyor = signal<boolean>(false);

  // Sefer arama
  sehirler = signal<Sehir[]>([]);
  kalkisSehirId = signal<number | null>(null);
  varisSehirId = signal<number | null>(null);
  seyahatTipi = signal<'TEK_YON' | 'GIDIS_DONUS'>('TEK_YON');

  readonly bugun = new Date().toLocaleDateString('en-CA');
  tarih = signal<string>(this.bugun);
  donusTarihi = signal<string>(this.bugun);

  seferler = signal<Sefer[]>([]);
  donusSeferler = signal<Sefer[]>([]);
  aramaYapildi = signal<boolean>(false);
  yukleniyor = signal<boolean>(false);

  // Gidiş koltuk seçimi
  seciliSeferId = signal<number | null>(null);
  koltuklar = signal<SeferKoltuk[]>([]);
  koltuklarYukleniyor = signal<boolean>(false);
  yolcular = signal<YolcuFormu[]>([]);

  // Dönüş koltuk seçimi
  seciliDonusSeferId = signal<number | null>(null);
  donusKoltuklar = signal<SeferKoltuk[]>([]);
  donusKoltuklarYukleniyor = signal<boolean>(false);
  donusYolcular = signal<YolcuFormu[]>([]);

  // Ödeme & sonuç
  odemeYontemi = signal<'NAKIT' | 'KREDI_KARTI'>('NAKIT');
  formHataMesaji = signal<string | null>(null);
  tahsilatAdimiAcik = signal<boolean>(false);
  satinAlmaYukleniyor = signal<boolean>(false);
  kesilenSiparis = signal<GiseSatisYaniti | null>(null);
  // Satış başarılı ama cevap beklenenden farklıysa (ör. dönüş biletleri kesilmediyse) gösterilir
  uyariMesaji = signal<string | null>(null);

  // Akış adımı: SECIM (sefer/koltuk/yolcu) -> TAHSILAT -> SONUC
  adim = computed<'SECIM' | 'TAHSILAT' | 'SONUC'>(() =>
    this.kesilenSiparis() ? 'SONUC' : this.tahsilatAdimiAcik() ? 'TAHSILAT' : 'SECIM'
  );

  aktifKoltukDuzeni = computed(() => {
    const liste = this.koltuklar();
    return liste.length > 0 ? liste[0].koltukDuzeni : '2+1';
  });

  koltukSiralari = computed(() =>
    this.koltuklariSirala(this.koltuklar(), this.aktifKoltukDuzeni())
  );

  aktifDonusKoltukDuzeni = computed(() => {
    const liste = this.donusKoltuklar();
    return liste.length > 0 ? liste[0].koltukDuzeni : '2+1';
  });

  donusKoltukSiralari = computed(() =>
    this.koltuklariSirala(this.donusKoltuklar(), this.aktifDonusKoltukDuzeni())
  );

  seciliGidisSeferi = computed(() =>
    this.seferler().find((s) => s.seferId === this.seciliSeferId()) ?? null
  );

  seciliDonusSeferi = computed(() =>
    this.donusSeferler().find((s) => s.seferId === this.seciliDonusSeferId()) ?? null
  );

  toplamTutar = computed(() => {
    const gs = this.seciliGidisSeferi();
    const gidis = gs ? this.yolcular().length * gs.tabanFiyat : 0;
    if (this.seyahatTipi() !== 'GIDIS_DONUS') return gidis;
    const ds = this.seciliDonusSeferi();
    return gidis + (ds ? this.donusYolcular().length * ds.tabanFiyat : 0);
  });

  // Gidiş-dönüşte "Tahsilata Geç" dönüş panelinde olduğu için hata mesajı da orada gösterilir
  hataGidisPanelinde = computed(
    () => this.seyahatTipi() === 'TEK_YON' || this.seciliDonusSeferId() === null
  );

  constructor() {
    this.subeYukle();
    this.sehirleriYukle();
  }

  private koltuklariSirala(liste: SeferKoltuk[], duzen: string): SeferKoltuk[][] {
    const siraBoyutu = duzen === '2+2' ? 4 : 3;
    const siralar: SeferKoltuk[][] = [];
    for (let i = 0; i < liste.length; i += siraBoyutu) {
      siralar.push(liste.slice(i, i + siraBoyutu));
    }
    return siralar;
  }

  subeYukle() {
    this.giseService.sube().subscribe({
      next: (s) => this.sube.set(s),
      error: (err: HttpErrorResponse) => {
        this.subeHata.set(err.error?.mesaj || 'Şube bilgisi alınamadı.');
      },
    });
  }

  sehirleriYukle() {
    this.http.get<Sehir[]>(`${API_URL}/seferler/sehirler`).subscribe({
      next: (data) => {
        this.sehirler.set(data);
        if (data.length >= 2) {
          this.kalkisSehirId.set(data[0].sehirId);
          this.varisSehirId.set(data[1].sehirId);
        }
      },
    });
  }

  yolcuTipiDegistir(tip: 'MISAFIR' | 'UYE') {
    this.yolcuTipi.set(tip);
    this.uyeAramaHata.set(null);
    if (tip === 'MISAFIR') {
      this.bulunanUye.set(null);
      this.uyeAramaTc.set('');
    }
  }

  uyeSorgula() {
    this.uyeAramaHata.set(null);
    this.bulunanUye.set(null);
    const tc = this.uyeAramaTc().trim();
    if (!/^[0-9]{11}$/.test(tc)) {
      this.uyeAramaHata.set('Lütfen 11 haneli T.C. Kimlik Numarası giriniz.');
      return;
    }

    this.uyeAraniyor.set(true);
    this.giseService.uyeAra(tc).subscribe({
      next: (uye) => {
        this.uyeAraniyor.set(false);
        this.bulunanUye.set(uye);
        // Seçili koltuk varsa ilk yolcunun bilgilerini otomatik doldur
        this.yolcular.update((liste) =>
          liste.map((y, idx) =>
            idx === 0
              ? {
                  ...y,
                  yolcuAdSoyad: uye.ad_soyad,
                  yolcuTc: uye.tc_kimlik_no,
                  cinsiyet: uye.cinsiyet ?? '',
                }
              : y
          )
        );
      },
      error: (err: HttpErrorResponse) => {
        this.uyeAraniyor.set(false);
        this.uyeAramaHata.set(
          err.error?.mesaj || err.error?.message || 'Kayıtlı üye bulunamadı.'
        );
      },
    });
  }

  // Seyahat tipi değişince eski arama sonuçları geçersiz kalır (dönüş seferleri aranmamış olabilir)
  seyahatTipiDegistir(tip: 'TEK_YON' | 'GIDIS_DONUS') {
    if (this.seyahatTipi() === tip) return;
    this.seyahatTipi.set(tip);
    this.secimleriSifirla();
    this.aramaSonuclariniSifirla();
  }

  // Seçilen seferleri, koltukları, yolcu formlarını ve tahsilat adımını temizler
  private secimleriSifirla() {
    this.seciliSeferId.set(null);
    this.koltuklar.set([]);
    this.yolcular.set([]);
    this.seciliDonusSeferId.set(null);
    this.donusKoltuklar.set([]);
    this.donusYolcular.set([]);
    this.tahsilatAdimiAcik.set(false);
    this.formHataMesaji.set(null);
  }

  private aramaSonuclariniSifirla() {
    this.seferler.set([]);
    this.donusSeferler.set([]);
    this.aramaYapildi.set(false);
  }

  private sayfaBasinaKaydir() {
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  // Sonuç ekranındaki "Yeni Satış": bir sonraki müşteri için sayfayı ilk haline döndürür
  yeniSatisBaslat() {
    this.kesilenSiparis.set(null);
    this.uyariMesaji.set(null);
    this.secimleriSifirla();
    this.aramaSonuclariniSifirla();
    this.yolcuTipiDegistir('MISAFIR');
    this.odemeYontemi.set('NAKIT');
    this.sayfaBasinaKaydir();
  }

  seferAra() {
    const kalkis = this.kalkisSehirId();
    const varis = this.varisSehirId();
    const tarihDegeri = this.tarih();

    // Eski sonuçlar temizlenir; doğrulama hatası arama formunun altında görünür
    this.secimleriSifirla();
    this.aramaSonuclariniSifirla();

    if (!kalkis || !varis || !tarihDegeri) {
      this.formHataMesaji.set('Lütfen kalkış, varış ve tarih seçiniz.');
      return;
    }
    if (this.seyahatTipi() === 'GIDIS_DONUS' && this.donusTarihi() < tarihDegeri) {
      this.formHataMesaji.set('Dönüş tarihi gidiş tarihinden önce olamaz.');
      return;
    }

    this.yukleniyor.set(true);
    this.aramaYapildi.set(true);

    const gidisUrl = `${API_URL}/seferler/ara?kalkisSehirId=${kalkis}&varisSehirId=${varis}&tarih=${tarihDegeri}`;
    this.http.get<Sefer[]>(gidisUrl).subscribe({
      next: (data) => {
        this.seferler.set(data);
        if (this.seyahatTipi() === 'GIDIS_DONUS') {
          const donusUrl = `${API_URL}/seferler/ara?kalkisSehirId=${varis}&varisSehirId=${kalkis}&tarih=${this.donusTarihi()}`;
          this.http.get<Sefer[]>(donusUrl).subscribe({
            next: (dData) => {
              this.donusSeferler.set(dData);
              this.yukleniyor.set(false);
            },
            error: () => this.yukleniyor.set(false),
          });
        } else {
          this.yukleniyor.set(false);
        }
      },
      error: () => this.yukleniyor.set(false),
    });
  }

  getTahminiVaris(kalkisZamani: string, sureDakika: number = 300): Date {
    const kalkis = new Date(kalkisZamani);
    return new Date(kalkis.getTime() + sureDakika * 60000);
  }

  koltukSeciminiAcKapat(seferId: number) {
    if (this.seciliSeferId() === seferId) {
      this.seciliSeferId.set(null);
      this.koltuklar.set([]);
      this.yolcular.set([]);
      return;
    }
    this.seciliSeferId.set(seferId);
    this.yolcular.set([]);
    this.kesilenSiparis.set(null);
    this.formHataMesaji.set(null);
    this.koltuklariYukle(seferId);
  }

  koltuklariYukle(seferId: number) {
    this.koltuklarYukleniyor.set(true);
    this.http.get<SeferKoltuk[]>(`${API_URL}/seferler/${seferId}/koltuklar`).subscribe({
      next: (data) => {
        this.koltuklar.set(data);
        // Bu arada satılmış koltuklar seçimden düşer
        this.yolcular.update((liste) =>
          liste.filter((y) => !data.some((k) => k.koltukNo === y.koltukNo && k.dolu))
        );
        this.koltuklarYukleniyor.set(false);
      },
      error: () => this.koltuklarYukleniyor.set(false),
    });
  }

  donusKoltukSeciminiAcKapat(seferId: number) {
    if (this.seciliDonusSeferId() === seferId) {
      this.seciliDonusSeferId.set(null);
      this.donusKoltuklar.set([]);
      this.donusYolcular.set([]);
      return;
    }
    this.seciliDonusSeferId.set(seferId);
    this.donusYolcular.set([]);
    this.kesilenSiparis.set(null);
    this.formHataMesaji.set(null);
    this.donusKoltuklariYukle(seferId);
  }

  donusKoltuklariYukle(seferId: number) {
    this.donusKoltuklarYukleniyor.set(true);
    this.http.get<SeferKoltuk[]>(`${API_URL}/seferler/${seferId}/koltuklar`).subscribe({
      next: (data) => {
        this.donusKoltuklar.set(data);
        this.donusYolcular.update((liste) =>
          liste.filter((y) => !data.some((k) => k.koltukNo === y.koltukNo && k.dolu))
        );
        this.donusKoltuklarYukleniyor.set(false);
      },
      error: () => this.donusKoltuklarYukleniyor.set(false),
    });
  }

  koltukSeciliMi(koltukNo: number): boolean {
    return this.yolcular().some((y) => y.koltukNo === koltukNo);
  }

  donusKoltukSeciliMi(koltukNo: number): boolean {
    return this.donusYolcular().some((y) => y.koltukNo === koltukNo);
  }

  koltukTikla(koltuk: SeferKoltuk) {
    if (koltuk.dolu || this.kesilenSiparis()) return;
    this.formHataMesaji.set(null);
    const mevcut = this.yolcular();
    if (mevcut.some((y) => y.koltukNo === koltuk.koltukNo)) {
      this.yolcular.set(mevcut.filter((y) => y.koltukNo !== koltuk.koltukNo));
      return;
    }
    if (mevcut.length >= 4) {
      this.formHataMesaji.set('Tek seferde en fazla 4 koltuk seçilebilir.');
      return;
    }
    const uye = this.bulunanUye();
    const ilkKoltukVeUyeVar = mevcut.length === 0 && uye !== null;
    this.yolcular.set(
      [
        ...mevcut,
        {
          koltukNo: koltuk.koltukNo,
          yolcuAdSoyad: ilkKoltukVeUyeVar ? uye.ad_soyad : '',
          yolcuTc: ilkKoltukVeUyeVar ? uye.tc_kimlik_no : '',
          cinsiyet: (ilkKoltukVeUyeVar ? uye.cinsiyet ?? '' : '') as 'E' | 'K' | '',
        },
      ].sort((a, b) => a.koltukNo - b.koltukNo)
    );
  }

  donusKoltukTikla(koltuk: SeferKoltuk) {
    if (koltuk.dolu || this.kesilenSiparis()) return;
    this.formHataMesaji.set(null);
    const mevcut = this.donusYolcular();
    if (mevcut.some((y) => y.koltukNo === koltuk.koltukNo)) {
      this.donusYolcular.set(mevcut.filter((y) => y.koltukNo !== koltuk.koltukNo));
      return;
    }
    if (mevcut.length >= 4) {
      this.formHataMesaji.set('Dönüş seferi için en fazla 4 koltuk seçilebilir.');
      return;
    }
    const gidisYolcu = this.yolcular()[mevcut.length];
    this.donusYolcular.set(
      [
        ...mevcut,
        {
          koltukNo: koltuk.koltukNo,
          yolcuAdSoyad: gidisYolcu?.yolcuAdSoyad ?? '',
          yolcuTc: gidisYolcu?.yolcuTc ?? '',
          cinsiyet: (gidisYolcu?.cinsiyet ?? '') as 'E' | 'K' | '',
        },
      ].sort((a, b) => a.koltukNo - b.koltukNo)
    );
  }

  yolcuGuncelle(koltukNo: number, alan: keyof YolcuFormu, deger: string) {
    this.yolcular.update((liste) =>
      liste.map((y) => (y.koltukNo === koltukNo ? { ...y, [alan]: deger } : y))
    );
  }

  donusYolcuGuncelle(koltukNo: number, alan: keyof YolcuFormu, deger: string) {
    this.donusYolcular.update((liste) =>
      liste.map((y) => (y.koltukNo === koltukNo ? { ...y, [alan]: deger } : y))
    );
  }

  private yolcuKontrol(liste: YolcuFormu[], etiket: string): string | null {
    if (liste.length === 0) return `${etiket} için en az bir koltuk seçiniz.`;
    for (const y of liste) {
      if (!y.yolcuAdSoyad.trim() || y.yolcuAdSoyad.trim().length < 3) {
        return `${etiket} - Koltuk ${y.koltukNo} için geçerli Ad Soyad giriniz.`;
      }
      if (!/^[0-9]{11}$/.test(y.yolcuTc.trim())) {
        return `${etiket} - Koltuk ${y.koltukNo} için 11 haneli T.C. Kimlik No giriniz.`;
      }
      if (y.cinsiyet !== 'E' && y.cinsiyet !== 'K') {
        return `${etiket} - Koltuk ${y.koltukNo} için cinsiyet seçiniz.`;
      }
    }
    return null;
  }

  // Yolcu bilgilerini doğrular ve ayrı tahsilat ekranına geçer
  tahsilataGec() {
    this.formHataMesaji.set(null);

    if (!this.seciliGidisSeferi()) {
      this.formHataMesaji.set('Lütfen bir gidiş seferi ve koltuk seçiniz.');
      return;
    }

    const gidisHata = this.yolcuKontrol(this.yolcular(), 'Gidiş');
    if (gidisHata) {
      this.formHataMesaji.set(gidisHata);
      return;
    }

    const gidisDonusMu = this.seyahatTipi() === 'GIDIS_DONUS';
    const donusSefer = this.seciliDonusSeferi();

    if (gidisDonusMu) {
      if (!donusSefer) {
        this.formHataMesaji.set('Lütfen dönüş seferi ve koltuk seçiniz.');
        return;
      }
      const donusHata = this.yolcuKontrol(this.donusYolcular(), 'Dönüş');
      if (donusHata) {
        this.formHataMesaji.set(donusHata);
        return;
      }
    }

    if (this.yolcuTipi() === 'UYE' && !this.bulunanUye()) {
      this.formHataMesaji.set('Kayıtlı üye seçiliyse önce T.C. ile üye sorgulayınız veya Misafir Yolcu seçiniz.');
      return;
    }

    this.tahsilatAdimiAcik.set(true);
    this.sayfaBasinaKaydir();
  }

  // Tahsilat ekranından koltuk/yolcu seçimine döner; seçimler korunur
  secimeGeriDon() {
    this.tahsilatAdimiAcik.set(false);
    this.formHataMesaji.set(null);
  }

  gisedenSatisiTamamla() {
    if (this.satinAlmaYukleniyor()) return;
    this.formHataMesaji.set(null);

    const sefer = this.seciliGidisSeferi();
    if (!sefer) {
      this.secimeGeriDon();
      this.formHataMesaji.set('Lütfen bir gidiş seferi ve koltuk seçiniz.');
      return;
    }

    const gidisDonusMu = this.seyahatTipi() === 'GIDIS_DONUS';
    const donusSefer = this.seciliDonusSeferi();

    this.satinAlmaYukleniyor.set(true);

    this.giseService
      .satis({
        seferId: sefer.seferId,
        odemeYontemi: this.odemeYontemi(),
        yolcular: this.yolcular().map((y) => ({
          koltukNo: y.koltukNo,
          yolcuAdSoyad: y.yolcuAdSoyad.trim(),
          yolcuTc: y.yolcuTc.trim(),
          cinsiyet: y.cinsiyet as 'E' | 'K',
        })),
        donusSeferId: gidisDonusMu && donusSefer ? donusSefer.seferId : null,
        donusYolcular:
          gidisDonusMu && donusSefer
            ? this.donusYolcular().map((y) => ({
                koltukNo: y.koltukNo,
                yolcuAdSoyad: y.yolcuAdSoyad.trim(),
                yolcuTc: y.yolcuTc.trim(),
                cinsiyet: y.cinsiyet as 'E' | 'K',
              }))
            : null,
        uyeTc: this.yolcuTipi() === 'UYE' ? this.bulunanUye()?.tc_kimlik_no ?? null : null,
      })
      .subscribe({
        next: (yanit) => {
          this.satinAlmaYukleniyor.set(false);

          // Gidiş-dönüş istendiği halde cevapta dönüş bileti yoksa sessizce "tamamlandı" demeyelim
          const donusEksik = gidisDonusMu && !yanit.biletler.some((b) => b.yon === 'DONUS');

          // Satış tamamlandı: eski arama/seçimlerle tekrar satış yapılamasın
          this.secimleriSifirla();
          this.aramaSonuclariniSifirla();
          this.kesilenSiparis.set(yanit);
          this.uyariMesaji.set(
            donusEksik
              ? 'Gidiş-dönüş satış istendi ancak yalnızca gidiş biletleri kesildi. Lütfen siparişi kontrol edin ve sistem yöneticisine bildirin.'
              : null
          );
          this.sayfaBasinaKaydir();
        },
        error: (err: HttpErrorResponse) => {
          this.satinAlmaYukleniyor.set(false);
          const mesaj =
            err.error?.mesaj || err.error?.message || 'Gişe satışı sırasında hata oluştu.';
          if (err.status === 409) {
            // Koltuk başkası tarafından alındı: seçime dön, şemayı yenile (satılan koltuk seçimden düşer)
            this.secimeGeriDon();
            this.koltuklariYukle(sefer.seferId);
            if (donusSefer) this.donusKoltuklariYukle(donusSefer.seferId);
          }
          this.formHataMesaji.set(mesaj);
        },
      });
  }
}