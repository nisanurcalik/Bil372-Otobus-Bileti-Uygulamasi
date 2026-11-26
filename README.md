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
