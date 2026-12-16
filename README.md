# Bil372-Otobus-Bileti-Uygulamasi

Bil372 Veritabanı dersi projesi. Müşterilerin sefer arayıp bilet aldığı, gişe görevlilerinin
satış yaptığı ve yöneticilerin otobüs, güzergah ve seferleri yönettiği bir otobüs bileti uygulaması.

Backend: Spring Boot (Java 17) + PostgreSQL · Frontend: Angular

## Çalıştırma

0. Proje kökünde `.env` dosyası oluşturun (git'te yok): `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`,
   `JWT_SECRET` (en az 32 karakter, ör. `openssl rand -base64 48`).
1. **Backend:** VS Code'da Run and Debug menüsünden **BackendApplication**'ı çalıştırın
   (`.env` otomatik yüklenir). Backend `http://localhost:8080` adresinde açılır.
2. **Frontend:**
   ```bash
   cd frontend
   npm install   # sadece ilk seferde
   npm start
   ```
   Tarayıcıda http://localhost:4200 adresine gidin.

## Test hesapları

Seed data'daki hesapların hepsinin şifresi `Test1234!`:

| E-posta | Rol |
|---|---|
| yonetici@otobus.test | Yönetici |
| gise.esenler@otobus.test | Gişe görevlisi |
| elif.kaya@ornek.test | Müşteri |
| musteri00001@ornek.test … musteri20000@ornek.test | Müşteri (büyük veri seti) |
| gise01@otobus.test … gise81@otobus.test | Gişe görevlisi, plaka kodundaki ilin otogar şubesi (şubesi olmayan iller) |

## Veri seti

`V308__buyuk_veri_seti.sql` veritabanına 81 ilin tamamını ve yaklaşık 670.000 satır veri ekler
(55 bin sefer, 194 bin bilet, 118 bin sipariş/ödeme, 20 bin müşteri, 32 bin değerlendirme).
Her il İstanbul ve Ankara'ya bağlıdır; seferler migration'ın çalıştığı günden 75 gün öncesi ile
45 gün sonrası arasındadır. Otobüs ve personel hatta özeldir, aynı otobüs/şoför/muavin çakışan
iki seferde yer almaz.

`V311__satis_verisi_buyutme.sql` mevcut seferlere toplu ek satış üretir; ana işlem tablolarının
(sipariş, ödeme, bilet) her biri 250.000 satırın üzerine çıkar. Dağılım V308 ile aynıdır, koltuklar
yalnızca boş koltuklardan atanır.
