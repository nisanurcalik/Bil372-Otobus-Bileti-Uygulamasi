import { Component, computed, inject, signal } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { TcDirective } from '../../core/tc';
import { CommonModule } from '@angular/common';
import { RouterLink } from '@angular/router';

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
  seferId?: number | null;
  yon?: string;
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
  donusSeferId?: number | null;
  seyahatTipi?: string;
  toplamTutar: number;
  odemeDurumu: string;
  islemZamani: string;
  biletler: KesilenBiletOzeti[];
}

@Component({
  selector: 'app-sefer-arama',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, TcDirective],
  templateUrl: './sefer-arama.html',
  styleUrl: './sefer-arama.scss'
})
export class SeferArama {
  private http = inject(HttpClient);

  sehirler = signal<Sehir[]>([]);
  kalkisSehirId = signal<number | null>(null);
  varisSehirId = signal<number | null>(null);

  // Tek Yön / Gidiş-Dönüş seçimi
  seyahatTipi = signal<'TEK_YON' | 'GIDIS_DONUS'>('TEK_YON');

  readonly bugun = new Date().toLocaleDateString('en-CA');
  tarih = signal<string>(this.bugun);
  donusTarihi = signal<string>(this.bugun);

  seferler = signal<Sefer[]>([]);
  donusSeferler = signal<Sefer[]>([]);
  aramaYapildi = signal<boolean>(false);
  yukleniyor = signal<boolean>(false);

  // Gidiş koltuk seçimi ve yolcu formu state'leri
  seciliSeferId = signal<number | null>(null);
  koltuklar = signal<SeferKoltuk[]>([]);
  koltuklarYukleniyor = signal<boolean>(false);
  yolcular = signal<YolcuBilgisi[]>([]);

  // Dönüş koltuk seçimi ve yolcu formu state'leri (Gidiş-Dönüş seçiliyse)
  seciliDonusSeferId = signal<number | null>(null);
  donusKoltuklar = signal<SeferKoltuk[]>([]);
  donusKoltuklarYukleniyor = signal<boolean>(false);
  donusYolcular = signal<YolcuBilgisi[]>([]);

  formHataMesaji = signal<string | null>(null);
  bilgiMesaji = signal<string | null>(null);
  // Arama formu doğrulama hatası (ör. dönüş tarihi gidişten önce); formun altında gösterilir
  aramaHataMesaji = signal<string | null>(null);

  // Ödeme ve Satın Alma Transaction state'leri
  odemeAdimiAcik = signal<boolean>(false);
  odemeYontemi = signal<string>('KREDI_KARTI');
  kartSahibi = signal<string>('');
  kartNo = signal<string>('');
  sonKullanma = signal<string>('');
  cvv = signal<string>('');
  satinAlmaYukleniyor = signal<boolean>(false);
  kesilenSiparis = signal<SatinAlmaResponse | null>(null);
  // Satış başarılı ama cevap beklenenden farklıysa (ör. dönüş biletleri kesilmediyse) gösterilir
  uyariMesaji = signal<string | null>(null);

  // Akış adımı: SECIM (sefer/koltuk/yolcu) -> ODEME -> SONUC
  adim = computed<'SECIM' | 'ODEME' | 'SONUC'>(() =>
    this.kesilenSiparis() ? 'SONUC' : this.odemeAdimiAcik() ? 'ODEME' : 'SECIM'
  );

  toplamTutar = computed(() => {
    const gs = this.seciliGidisSeferi();
    const gidis = gs ? this.yolcular().length * gs.tabanFiyat : 0;
    if (this.seyahatTipi() !== 'GIDIS_DONUS') return gidis;
    const ds = this.seciliDonusSeferi();
    return gidis + (ds ? this.donusYolcular().length * ds.tabanFiyat : 0);
  });

  // Gidiş-dönüşte "Ödemeye Geç" dönüş panelinde olduğu için hata mesajı da orada gösterilir
  hataGidisPanelinde = computed(() =>
    this.seyahatTipi() === 'TEK_YON' || this.seciliDonusSeferId() === null
  );

  aktifKoltukDuzeni = computed(() => {
    const liste = this.koltuklar();
    return liste.length > 0 ? liste[0].koltukDuzeni : '2+1';
  });

  koltukSiralari = computed(() => {
    return this.koltuklariSirala(this.koltuklar(), this.aktifKoltukDuzeni());
  });

  aktifDonusKoltukDuzeni = computed(() => {
    const liste = this.donusKoltuklar();
    return liste.length > 0 ? liste[0].koltukDuzeni : '2+1';
  });

  donusKoltukSiralari = computed(() => {
    return this.koltuklariSirala(this.donusKoltuklar(), this.aktifDonusKoltukDuzeni());
  });

  seciliGidisSeferi = computed(() =>
    this.seferler().find(s => s.seferId === this.seciliSeferId()) ?? null
  );

  seciliDonusSeferi = computed(() =>
    this.donusSeferler().find(s => s.seferId === this.seciliDonusSeferId()) ?? null
  );

  constructor() {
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

  // Seyahat tipi değişince eski arama sonuçları geçersiz kalır (dönüş seferleri aranmamış olabilir)
  seyahatTipiDegistir(tip: 'TEK_YON' | 'GIDIS_DONUS') {
    if (this.seyahatTipi() === tip) return;
    this.seyahatTipi.set(tip);
    this.aramaHataMesaji.set(null);
    this.secimleriSifirla();
    this.aramaSonuclariniSifirla();
  }

  // Seçilen seferleri, koltukları, yolcu formlarını ve ödeme adımını temizler
  private secimleriSifirla() {
    this.seciliSeferId.set(null);
    this.koltuklar.set([]);
    this.yolcular.set([]);
    this.seciliDonusSeferId.set(null);
    this.donusKoltuklar.set([]);
    this.donusYolcular.set([]);
    this.odemeAdimiAcik.set(false);
    this.formHataMesaji.set(null);
    this.bilgiMesaji.set(null);
  }

  private aramaSonuclariniSifirla() {
    this.seferler.set([]);
    this.donusSeferler.set([]);
    this.aramaYapildi.set(false);
  }

  private kartBilgileriniTemizle() {
    this.odemeYontemi.set('KREDI_KARTI');
    this.kartSahibi.set('');
    this.kartNo.set('');
    this.sonKullanma.set('');
    this.cvv.set('');
  }

  private sayfaBasinaKaydir() {
    window.scrollTo({ top: 0, behavior: 'smooth' });
  }

  // Sonuç ekranındaki "Yeni Bilet Ara": sayfayı ilk açıldığı haline döndürür
  yeniAramaBaslat() {
    this.kesilenSiparis.set(null);
    this.uyariMesaji.set(null);
    this.aramaHataMesaji.set(null);
    this.secimleriSifirla();
    this.aramaSonuclariniSifirla();
    this.kartBilgileriniTemizle();
    this.sayfaBasinaKaydir();
  }

  seferAra() {
    const kalkis = this.kalkisSehirId();
    const varis = this.varisSehirId();
    const tarihDegeri = this.tarih();
    this.aramaHataMesaji.set(null);

    if (!kalkis || !varis || !tarihDegeri) {
      this.aramaHataMesaji.set('Lütfen kalkış şehri, varış şehri ve tarih seçiniz.');
      return;
    }

    if (this.seyahatTipi() === 'GIDIS_DONUS') {
      if (!this.donusTarihi()) {
        this.aramaHataMesaji.set('Lütfen dönüş tarihi seçiniz.');
        return;
      }
      if (this.donusTarihi() < tarihDegeri) {
        this.aramaHataMesaji.set('Dönüş tarihi gidiş tarihinden önce olamaz.');
        return;
      }
    }

    this.secimleriSifirla();
    this.aramaSonuclariniSifirla();
    this.yukleniyor.set(true);
    this.aramaYapildi.set(true);

    const gidisUrl = `http://localhost:8080/api/seferler/ara?kalkisSehirId=${kalkis}&varisSehirId=${varis}&tarih=${tarihDegeri}`;

    this.http.get<Sefer[]>(gidisUrl).subscribe({
      next: (data) => {
        this.seferler.set(data);
        if (this.seyahatTipi() === 'GIDIS_DONUS') {
          const donusUrl = `http://localhost:8080/api/seferler/ara?kalkisSehirId=${varis}&varisSehirId=${kalkis}&tarih=${this.donusTarihi()}`;
          this.http.get<Sefer[]>(donusUrl).subscribe({
            next: (donusData) => {
              this.donusSeferler.set(donusData);
              this.yukleniyor.set(false);
            },
            error: () => this.yukleniyor.set(false)
          });
        } else {
          this.yukleniyor.set(false);
        }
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

  // Gidiş seferi koltuk seçimi aç/kapat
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
        // Bu arada satılmış koltuklar seçimden düşer
        this.yolcular.update(liste => liste.filter(y => !data.some(k => k.koltukNo === y.koltukNo && k.dolu)));
        this.koltuklarYukleniyor.set(false);
      },
      error: (err) => {
        console.error('Koltuklar yüklenirken hata oluştu:', err);
        this.koltuklarYukleniyor.set(false);
      }
    });
  }

  // Dönüş seferi koltuk seçimi aç/kapat
  donusKoltukSeciminiAcKapat(seferId: number) {
    if (this.seciliDonusSeferId() === seferId) {
      this.seciliDonusSeferId.set(null);
      this.donusKoltuklar.set([]);
      this.donusYolcular.set([]);
      this.formHataMesaji.set(null);
      this.odemeAdimiAcik.set(false);
      return;
    }

    this.seciliDonusSeferId.set(seferId);
    this.donusYolcular.set([]);
    this.formHataMesaji.set(null);
    this.odemeAdimiAcik.set(false);
    this.kesilenSiparis.set(null);
    this.donusKoltuklariYukle(seferId);
  }

  donusKoltuklariYukle(seferId: number) {
    this.donusKoltuklarYukleniyor.set(true);
    this.http.get<SeferKoltuk[]>(`http://localhost:8080/api/seferler/${seferId}/koltuklar`).subscribe({
      next: (data) => {
        this.donusKoltuklar.set(data);
        this.donusYolcular.update(liste => liste.filter(y => !data.some(k => k.koltukNo === y.koltukNo && k.dolu)));
        this.donusKoltuklarYukleniyor.set(false);
      },
      error: () => this.donusKoltuklarYukleniyor.set(false)
    });
  }

  koltukSeciliMi(koltukNo: number): boolean {
    return this.yolcular().some(y => y.koltukNo === koltukNo);
  }

  donusKoltukSeciliMi(koltukNo: number): boolean {
    return this.donusYolcular().some(y => y.koltukNo === koltukNo);
  }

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

  donusKoltukTikla(koltuk: SeferKoltuk) {
    if (koltuk.dolu || this.kesilenSiparis()) return;

    this.formHataMesaji.set(null);
    this.odemeAdimiAcik.set(false);
    const mevcut = this.donusYolcular();
    const varMi = mevcut.some(y => y.koltukNo === koltuk.koltukNo);

    if (varMi) {
      this.donusYolcular.set(mevcut.filter(y => y.koltukNo !== koltuk.koltukNo));
    } else {
      if (mevcut.length >= 4) {
        this.formHataMesaji.set('Dönüş seferi için en fazla 4 koltuk seçebilirsiniz.');
        return;
      }
      // Gidişte aynı sıradaki yolcu bilgisi varsa otomatik ön doldur
      const gidisYolcu = this.yolcular()[mevcut.length];
      const yeniListe = [...mevcut, {
        koltukNo: koltuk.koltukNo,
        yolcuAdSoyad: gidisYolcu?.yolcuAdSoyad ?? '',
        yolcuTc: gidisYolcu?.yolcuTc ?? '',
        cinsiyet: (gidisYolcu?.cinsiyet ?? '') as 'E' | 'K' | ''
      }].sort((a, b) => a.koltukNo - b.koltukNo);

      this.donusYolcular.set(yeniListe);
    }
  }

  yolcuGuncelle(koltukNo: number, alan: keyof YolcuBilgisi, deger: string) {
    this.yolcular.update(liste =>
      liste.map(y => y.koltukNo === koltukNo ? { ...y, [alan]: deger } : y)
    );
  }

  donusYolcuGuncelle(koltukNo: number, alan: keyof YolcuBilgisi, deger: string) {
    this.donusYolcular.update(liste =>
      liste.map(y => y.koltukNo === koltukNo ? { ...y, [alan]: deger } : y)
    );
  }

  gidisBilgileriniDonuseKopyala() {
    const gidis = this.yolcular();
    this.donusYolcular.update(liste =>
      liste.map((y, idx) => {
        const kaynak = gidis[idx];
        return kaynak
          ? { ...y, yolcuAdSoyad: kaynak.yolcuAdSoyad, yolcuTc: kaynak.yolcuTc, cinsiyet: kaynak.cinsiyet }
          : y;
      })
    );
  }

  private yolcuListesiKontrol(liste: YolcuBilgisi[], etiket: string): string | null {
    if (liste.length === 0) {
      return `${etiket} için lütfen en az bir koltuk seçiniz.`;
    }
    for (const yolcu of liste) {
      if (!yolcu.yolcuAdSoyad.trim() || yolcu.yolcuAdSoyad.trim().length < 3) {
        return `${etiket} - ${yolcu.koltukNo} numaralı koltuk için geçerli bir Ad Soyad giriniz.`;
      }
      if (!/^[0-9]{11}$/.test(yolcu.yolcuTc.trim())) {
        return `${etiket} - ${yolcu.koltukNo} numaralı koltuk için 11 haneli T.C. Kimlik Numarası giriniz.`;
      }
      if (yolcu.cinsiyet !== 'E' && yolcu.cinsiyet !== 'K') {
        return `${etiket} - ${yolcu.koltukNo} numaralı koltuk için yolcu cinsiyeti seçiniz.`;
      }
    }
    return null;
  }

  // Yolcu bilgilerini doğrular ve ayrı ödeme ekranına geçer
  odemeyeGec() {
    this.formHataMesaji.set(null);
    this.bilgiMesaji.set(null);

    if (!this.seciliGidisSeferi()) {
      this.formHataMesaji.set('Lütfen bir gidiş seferi ve koltuk seçiniz.');
      return;
    }

    const gidisHata = this.yolcuListesiKontrol(this.yolcular(), 'Gidiş');
    if (gidisHata) {
      this.formHataMesaji.set(gidisHata);
      return;
    }

    if (this.seyahatTipi() === 'GIDIS_DONUS') {
      const donusSefer = this.seciliDonusSeferi();
      if (!donusSefer) {
        this.formHataMesaji.set('Lütfen aşağıdaki listeden bir dönüş seferi ve koltuk seçiniz.');
        return;
      }
      const donusHata = this.yolcuListesiKontrol(this.donusYolcular(), 'Dönüş');
      if (donusHata) {
        this.formHataMesaji.set(donusHata);
        return;
      }
    }

    this.odemeAdimiAcik.set(true);
    this.sayfaBasinaKaydir();
  }

  // Ödeme ekranından koltuk/yolcu seçimine döner; seçimler korunur
  secimeGeriDon() {
    this.odemeAdimiAcik.set(false);
    this.formHataMesaji.set(null);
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
  satinAlmayiTamamla() {
    if (this.satinAlmaYukleniyor()) return;
    this.formHataMesaji.set(null);

    const sefer = this.seciliGidisSeferi();
    if (!sefer) {
      this.secimeGeriDon();
      this.formHataMesaji.set('Lütfen bir gidiş seferi ve koltuk seçiniz.');
      return;
    }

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

    const gidisDonusMu = this.seyahatTipi() === 'GIDIS_DONUS';
    const donusSefer = this.seciliDonusSeferi();

    const payload = {
      seferId: sefer.seferId,
      odemeYontemi: this.odemeYontemi(),
      yolcular: this.yolcular().map(y => ({
        koltukNo: y.koltukNo,
        yolcuAdSoyad: y.yolcuAdSoyad.trim(),
        yolcuTc: y.yolcuTc.trim(),
        cinsiyet: y.cinsiyet
      })),
      donusSeferId: gidisDonusMu && donusSefer ? donusSefer.seferId : null,
      donusYolcular: gidisDonusMu && donusSefer
        ? this.donusYolcular().map(y => ({
            koltukNo: y.koltukNo,
            yolcuAdSoyad: y.yolcuAdSoyad.trim(),
            yolcuTc: y.yolcuTc.trim(),
            cinsiyet: y.cinsiyet
          }))
        : null
    };

    this.satinAlmaYukleniyor.set(true);

    this.http.post<SatinAlmaResponse>('http://localhost:8080/api/musteri/satin-al', payload).subscribe({
      next: (yanit) => {
        this.satinAlmaYukleniyor.set(false);

        // Gidiş-dönüş istendiği halde cevapta dönüş bileti yoksa sessizce "başarılı" demeyelim
        const donusEksik = gidisDonusMu && !yanit.biletler.some(b => b.yon === 'DONUS');

        // Satış tamamlandı: eski arama/seçim/kart bilgileriyle tekrar işlem yapılamasın
        this.secimleriSifirla();
        this.aramaSonuclariniSifirla();
        this.kartBilgileriniTemizle();
        this.kesilenSiparis.set(yanit);
        this.uyariMesaji.set(donusEksik
          ? 'Gidiş-dönüş bilet istendi ancak yalnızca gidiş biletleri kesildi. Lütfen Biletlerim sayfasını kontrol edin ve sistem yöneticisine bildirin.'
          : null);
        this.sayfaBasinaKaydir();
      },
      error: (err: HttpErrorResponse) => {
        this.satinAlmaYukleniyor.set(false);
        const mesaj = err.error?.mesaj || err.error?.message || 'Satın alma işlemi sırasında hata oluştu, işlem geri alındı (Rollback).';

        if (err.status === 409) {
          // Koltuk başkası tarafından alındı: seçime dön, şemayı yenile (satılan koltuk seçimden düşer)
          this.secimeGeriDon();
          this.koltuklariYukle(sefer.seferId);
          if (donusSefer) this.donusKoltuklariYukle(donusSefer.seferId);
        }
        this.formHataMesaji.set(mesaj);
      }
    });
  }
}