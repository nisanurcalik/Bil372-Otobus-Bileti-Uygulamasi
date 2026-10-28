# Bil372-Otobus-Bileti-Uygulamasi
Bil372 Veritabanı dersi projesi

## Yerel ayarlar (.env)

Proje kökündeki `.env` dosyası git'e gönderilmez; her geliştirici kendisi oluşturur:

```
DB_URL=...
DB_USERNAME=...
DB_PASSWORD=...
JWT_SECRET=...
```

`JWT_SECRET`, giriş token'larını imzalayan gizli anahtardır ve en az 32 karakter olmalıdır.
Rastgele üretmek için: `openssl rand -base64 48`. Eksikse backend açılmaz.

## Test hesapları

Seed data'daki hesapların hepsinin şifresi `Test1234!`:

| E-posta | Rol |
|---|---|
| yonetici@otobus.test | Yönetici |
| gise.esenler@otobus.test | Gişe görevlisi |
| elif.kaya@ornek.test | Müşteri |
