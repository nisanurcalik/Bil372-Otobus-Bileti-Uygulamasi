-- ============================================================
-- V303: Seed data
-- Furkan – Hafta 2
-- ============================================================
-- Bağımlılık: V100, V101, V200, V300, V301
-- Sefer arama, koltuk şeması, biletlerim ve raporlar bu veriyle test
-- edilir. Sefer tarihleri migration'ın çalıştığı güne göre üretilir:
-- bugünden 7 gün öncesi ile 30 gün sonrası arası.
--
-- Test hesapları (hepsinin şifresi: Test1234!, BCrypt ile hash'li)
--   yonetici@otobus.test           Yönetici
--   gise.esenler@otobus.test       Gişe görevlisi, İstanbul Esenler Şubesi
--   gise.asti@otobus.test          Gişe görevlisi, Ankara AŞTİ Şubesi
--   gise.izmir@otobus.test         Gişe görevlisi, İzmir Otogar Şubesi
--   elif.kaya@ornek.test           Müşteri (+ ayse.demir, mehmet.oz,
--                                  zeynep.arslan, can.yildiz)
--   Şoför ve muavinler sisteme giriş yapmaz (sofor01.., muavin01..).
--
-- ID aralıkları (kullanici_id)
--   1       yönetici
--   2–4     gişe görevlisi
--   5–18    muavin (14)    → otobüs b'nin muavini: 4 + b
--   19–46   şoför (28)     → otobüs b'nin 1. şoförü: 18 + b, 2. şoförü: 32 + b
--   47–51   müşteri
-- ============================================================

-- ------------------------------------------------------------
-- Şehir, terminal, şube
-- ------------------------------------------------------------
INSERT INTO sehir (sehir_id, sehir_adi) VALUES
    (1, 'İstanbul'),
    (2, 'Ankara'),
    (3, 'İzmir'),
    (4, 'Bursa'),
    (5, 'Antalya'),
    (6, 'Eskişehir'),
    (7, 'Konya'),
    (8, 'Trabzon');

INSERT INTO terminal (terminal_id, sehir_id, terminal_adi) VALUES
    (1, 1, 'Esenler Otogarı'),
    (2, 1, 'Alibeyköy Cep Otogarı'),
    (3, 2, 'AŞTİ'),
    (4, 3, 'İzmir Otogarı'),
    (5, 4, 'Bursa Şehirlerarası Otobüs Terminali'),
    (6, 5, 'Antalya Otogarı'),
    (7, 6, 'Eskişehir Otogarı'),
    (8, 7, 'Konya Otogarı'),
    (9, 8, 'Trabzon Otogarı');

INSERT INTO sube (sube_id, terminal_id, sube_adi, telefon) VALUES
    (1, 1, 'Esenler Şubesi',     '02126580001'),
    (2, 3, 'AŞTİ Şubesi',        '03122240002'),
    (3, 4, 'İzmir Otogar Şubesi','02324720003'),
    (4, 2, 'Alibeyköy Şubesi',   '02126250004'),
    (5, 6, 'Antalya Şubesi',     '02423310005');

-- ------------------------------------------------------------
-- Kullanıcılar ve personel
-- ------------------------------------------------------------
-- Yönetici ve gişe görevlileri
INSERT INTO kullanici (kullanici_id, ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi) VALUES
    (1, 'Ahmet', 'Yılmaz', 'yonetici@otobus.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05320000001', 'PERSONEL'),
    (2, 'Selin', 'Aydın',  'gise.esenler@otobus.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05320000002', 'PERSONEL'),
    (3, 'Burak', 'Şahin',  'gise.asti@otobus.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05320000003', 'PERSONEL'),
    (4, 'Deniz', 'Koç',    'gise.izmir@otobus.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05320000004', 'PERSONEL');

-- Muavin (5–18) ve şoför (19–46): isimler listelerden üretilir
INSERT INTO kullanici (kullanici_id, ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi)
SELECT i,
       (ARRAY['Ali','Veli','Hüseyin','Mustafa','Emre','Kemal','Hakan','Serkan',
              'Okan','Cem','Tolga','Volkan','Yusuf','Kadir','Onur','Barış'])[1 + i % 16],
       (ARRAY['Demir','Çelik','Yıldız','Öztürk','Aksoy','Kurt','Polat','Erdem',
              'Doğan','Arslan','Kılıç','Aslan','Güneş','Bulut','Tekin','Uçar'])[1 + (i * 7) % 16],
       CASE WHEN i <= 18
            THEN 'muavin' || lpad((i - 4)::text, 2, '0') || '@otobus.test'
            ELSE 'sofor'  || lpad((i - 18)::text, 2, '0') || '@otobus.test'
       END,
       '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq',
       '0533' || lpad(i::text, 7, '0'),
       'PERSONEL'
FROM generate_series(5, 46) AS i;

INSERT INTO personel (kullanici_id, sicil_no, ise_giris_tarihi, personel_tipi)
SELECT i,
       'P' || lpad(i::text, 4, '0'),
       DATE '2012-01-01' + (i * 97) % 4000,
       CASE WHEN i = 1     THEN 'YONETICI'
            WHEN i <= 4    THEN 'GISE_GOREVLISI'
            WHEN i <= 18   THEN 'MUAVIN'
            ELSE                'SOFOR'
       END
FROM generate_series(1, 46) AS i;

INSERT INTO yonetici (kullanici_id, yetki_seviyesi) VALUES (1, 2);

INSERT INTO gise_gorevlisi (kullanici_id, sube_id) VALUES
    (2, 1),
    (3, 2),
    (4, 3);

INSERT INTO muavin (kullanici_id)
SELECT i FROM generate_series(5, 18) AS i;

INSERT INTO sofor (kullanici_id, ehliyet_sinifi, src_belge_no)
SELECT i, 'D', 'SRC2-' || lpad((100000 + i)::text, 6, '0')
FROM generate_series(19, 46) AS i;

-- Müşteriler
INSERT INTO kullanici (kullanici_id, ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi) VALUES
    (47, 'Elif',   'Kaya',    'elif.kaya@ornek.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05551110047', 'MUSTERI'),
    (48, 'Ayşe',   'Demir',   'ayse.demir@ornek.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05551110048', 'MUSTERI'),
    (49, 'Mehmet', 'Öz',      'mehmet.oz@ornek.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05551110049', 'MUSTERI'),
    (50, 'Zeynep', 'Arslan',  'zeynep.arslan@ornek.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', NULL,          'MUSTERI'),
    (51, 'Can',    'Yıldız',  'can.yildiz@ornek.test',
        '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq', '05551110051', 'MUSTERI');

INSERT INTO musteri (kullanici_id)
SELECT i FROM generate_series(47, 51) AS i;

-- ------------------------------------------------------------
-- Otobüs ve koltuklar
-- ------------------------------------------------------------
-- Tek numaralı otobüsler 2+1 (39 koltuk), çift numaralılar 2+2 (40 koltuk)
INSERT INTO otobus (otobus_id, plaka, model, koltuk_duzeni) VALUES
    (1,  '34 OTB 101', 'Mercedes-Benz Travego',  '2+1'),
    (2,  '34 OTB 102', 'Mercedes-Benz Tourismo', '2+2'),
    (3,  '34 OTB 103', 'Neoplan Cityliner',      '2+1'),
    (4,  '34 OTB 104', 'Temsa Maraton',          '2+2'),
    (5,  '06 OTB 105', 'Mercedes-Benz Travego',  '2+1'),
    (6,  '06 OTB 106', 'MAN Lion''s Coach',      '2+2'),
    (7,  '16 OTB 107', 'Temsa Safir',            '2+1'),
    (8,  '16 OTB 108', 'Mercedes-Benz Tourismo', '2+2'),
    (9,  '06 OTB 109', 'Neoplan Cityliner',      '2+1'),
    (10, '06 OTB 110', 'Temsa Maraton',          '2+2'),
    (11, '06 OTB 111', 'Mercedes-Benz Travego',  '2+1'),
    (12, '06 OTB 112', 'MAN Lion''s Coach',      '2+2'),
    (13, '42 OTB 113', 'Temsa Safir',            '2+1'),
    (14, '42 OTB 114', 'Mercedes-Benz Tourismo', '2+2');

-- 2+1: her sırada 1 tekli + 2 çiftli koltuk (13 sıra)
-- 2+2: her sırada 4 çiftli koltuk (10 sıra)
INSERT INTO koltuk (otobus_id, koltuk_no, koltuk_tipi)
SELECT o.otobus_id,
       n,
       CASE WHEN o.koltuk_duzeni = '2+1' AND n % 3 = 1 THEN 'TEKLI' ELSE 'CIFTLI' END
FROM otobus o
CROSS JOIN LATERAL generate_series(
    1, CASE o.koltuk_duzeni WHEN '2+1' THEN 39 ELSE 40 END
) AS n;

-- ------------------------------------------------------------
-- Güzergahlar: her hat iki yönlü (tek id gidiş, çift id dönüş)
-- ------------------------------------------------------------
INSERT INTO guzergah (guzergah_id, guzergah_adi, kalkis_terminal_id, varis_terminal_id, tahmini_sure, mesafe_km) VALUES
    (1,  'İstanbul - Ankara',  1, 3, 360, 450),
    (2,  'Ankara - İstanbul',  3, 1, 360, 450),
    (3,  'İstanbul - İzmir',   1, 4, 480, 480),
    (4,  'İzmir - İstanbul',   4, 1, 480, 480),
    (5,  'Ankara - İzmir',     3, 4, 510, 580),
    (6,  'İzmir - Ankara',     4, 3, 510, 580),
    (7,  'İstanbul - Bursa',   2, 5, 180, 155),
    (8,  'Bursa - İstanbul',   5, 2, 180, 155),
    (9,  'Ankara - Antalya',   3, 6, 480, 480),
    (10, 'Antalya - Ankara',   6, 3, 480, 480),
    (11, 'Ankara - Eskişehir', 3, 7, 180, 235),
    (12, 'Eskişehir - Ankara', 7, 3, 180, 235),
    (13, 'Ankara - Konya',     3, 8, 210, 260),
    (14, 'Konya - Ankara',     8, 3, 210, 260);

-- ------------------------------------------------------------
-- Seferler
-- ------------------------------------------------------------
-- Hat p (1–7) için iki otobüs:
--   gündüz otobüsü (2p-1): 08:00 gidiş, 18:00 dönüş
--   gece otobüsü   (2p)  : 23:30, günaşırı gidiş / dönüş
-- Fiyat mesafeye göre: km başına 1.6 TL, 10 TL'ye yukarı yuvarlanır
WITH gun AS (
    SELECT CURRENT_DATE + d AS tarih
    FROM generate_series(-7, 30) AS d
),
plan AS (
    SELECT g.tarih, p,
           2 * p - 1 AS guzergah_id, 2 * p - 1 AS otobus_id, TIME '08:00' AS saat
    FROM gun g CROSS JOIN generate_series(1, 7) AS p
    UNION ALL
    SELECT g.tarih, p,
           2 * p, 2 * p - 1, TIME '18:00'
    FROM gun g CROSS JOIN generate_series(1, 7) AS p
    UNION ALL
    SELECT g.tarih, p,
           CASE WHEN (g.tarih - DATE '2000-01-01') % 2 = 0 THEN 2 * p - 1 ELSE 2 * p END,
           2 * p, TIME '23:30'
    FROM gun g CROSS JOIN generate_series(1, 7) AS p
)
INSERT INTO sefer (guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat)
SELECT pl.guzergah_id,
       pl.otobus_id,
       4 + pl.otobus_id,
       pl.tarih + pl.saat,
       CEIL(gz.mesafe_km * 1.6 / 10) * 10
FROM plan pl
JOIN guzergah gz ON gz.guzergah_id = pl.guzergah_id
ORDER BY pl.tarih + pl.saat, pl.guzergah_id;

-- Her sefere otobüsün 1. şoförü; 5 saatten uzun hatlara 2. şoför de
INSERT INTO sefer_sofor (sefer_id, sofor_id, surus_sirasi)
SELECT s.sefer_id, 18 + s.otobus_id, 1
FROM sefer s;

INSERT INTO sefer_sofor (sefer_id, sofor_id, surus_sirasi)
SELECT s.sefer_id, 32 + s.otobus_id, 2
FROM sefer s
JOIN guzergah gz ON gz.guzergah_id = s.guzergah_id
WHERE gz.tahmini_sure >= 300;

-- Aramada görünmemesi gereken iptal edilmiş bir sefer
UPDATE sefer
SET sefer_durumu = 'IPTAL'
WHERE guzergah_id = 3
  AND kalkis_zamani = (CURRENT_DATE + 2) + TIME '08:00';

-- ------------------------------------------------------------
-- Örnek satışlar
-- ------------------------------------------------------------
--   1: online, 2 koltuk                      5: online, geçmiş sefer (değerlendirildi)
--   2: online, gidiş-dönüş                   6: online, iptal edilmiş ve iade edilmiş
--   3: gişe, üye olmayan yolcu (nakit)       7: gişe, üye müşteri (kredi kartı)
--   4: online, geçmiş sefer (değerlendirildi)
INSERT INTO siparis (siparis_id, musteri_id, siparis_tarihi, siparis_durumu) VALUES
    (1, 47,   CURRENT_DATE - 1  + TIME '21:14', 'AKTIF'),
    (2, 48,   CURRENT_DATE - 2  + TIME '10:42', 'AKTIF'),
    (3, NULL, CURRENT_DATE      + TIME '07:35', 'AKTIF'),
    (4, 49,   CURRENT_DATE - 10 + TIME '13:05', 'AKTIF'),
    (5, 47,   CURRENT_DATE - 6  + TIME '19:50', 'AKTIF'),
    (6, 50,   CURRENT_DATE - 1  + TIME '16:20', 'IPTAL'),
    (7, 51,   CURRENT_DATE      + TIME '09:10', 'AKTIF');

INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc,
                   cinsiyet, bilet_fiyati, satis_kanali, bilet_durumu)
SELECT v.siparis_id, s.sefer_id, v.koltuk_no, v.sube_id, v.yolcu_ad_soyad, v.yolcu_tc,
       v.cinsiyet, s.taban_fiyat, v.satis_kanali, v.bilet_durumu
FROM (VALUES
    (1, 1,  1, TIME '08:00',  5, NULL::INTEGER, 'Elif Kaya',     '18274635290', 'K', 'ONLINE', 'AKTIF'),
    (1, 1,  1, TIME '08:00',  6, NULL,          'Murat Kaya',    '18274635362', 'E', 'ONLINE', 'AKTIF'),
    (2, 3,  3, TIME '08:00', 10, NULL,          'Ayşe Demir',    '24681357904', 'K', 'ONLINE', 'AKTIF'),
    (2, 4,  5, TIME '18:00', 10, NULL,          'Ayşe Demir',    '24681357904', 'K', 'ONLINE', 'AKTIF'),
    (3, 1,  1, TIME '08:00',  1, 1,             'Hasan Çelik',   '31415926538', 'E', 'GISE',   'AKTIF'),
    (4, 1, -3, TIME '08:00', 12, NULL,          'Mehmet Öz',     '42719305866', 'E', 'ONLINE', 'AKTIF'),
    (5, 2, -2, TIME '18:00',  3, NULL,          'Elif Kaya',     '18274635290', 'K', 'ONLINE', 'AKTIF'),
    (6, 5,  4, TIME '08:00',  7, NULL,          'Zeynep Arslan', '53197428610', 'K', 'ONLINE', 'IPTAL'),
    (7, 2,  1, TIME '18:00', 20, 2,             'Can Yıldız',    '60817253948', 'E', 'GISE',   'AKTIF')
) AS v(siparis_id, guzergah_id, gun, saat, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc,
       cinsiyet, satis_kanali, bilet_durumu)
JOIN sefer s
  ON s.guzergah_id = v.guzergah_id
 AND s.kalkis_zamani = (CURRENT_DATE + v.gun) + v.saat
ORDER BY v.siparis_id, v.koltuk_no;

-- Ödeme tutarı siparişteki bilet fiyatlarının toplamıdır
INSERT INTO odeme (siparis_id, tutar, odeme_yontemi, odeme_durumu)
SELECT b.siparis_id,
       SUM(b.bilet_fiyati),
       CASE WHEN b.siparis_id = 3 THEN 'NAKIT' ELSE 'KREDI_KARTI' END,
       CASE WHEN b.siparis_id = 6 THEN 'IADE_EDILDI' ELSE 'BASARILI' END
FROM bilet b
GROUP BY b.siparis_id
ORDER BY b.siparis_id;

-- Geçmiş seferlere değerlendirme
INSERT INTO degerlendirme (musteri_id, sefer_id, puan, yorum, degerlendirme_tarihi)
SELECT sp.musteri_id, b.sefer_id, v.puan, v.yorum, s.kalkis_zamani + INTERVAL '1 day'
FROM (VALUES
    (4, 5, 'Zamanında kalktı, muavin çok ilgiliydi.'),
    (5, 4, 'Rahat bir yolculuktu, mola biraz uzun sürdü.')
) AS v(siparis_id, puan, yorum)
JOIN siparis sp ON sp.siparis_id = v.siparis_id
JOIN bilet b    ON b.siparis_id  = v.siparis_id
JOIN sefer s    ON s.sefer_id    = b.sefer_id;

-- ------------------------------------------------------------
-- Açık id verilen tabloların sequence'larını ileri al
-- ------------------------------------------------------------
SELECT setval(pg_get_serial_sequence('kullanici', 'kullanici_id'), (SELECT MAX(kullanici_id) FROM kullanici));
SELECT setval(pg_get_serial_sequence('sehir',     'sehir_id'),     (SELECT MAX(sehir_id)     FROM sehir));
SELECT setval(pg_get_serial_sequence('terminal',  'terminal_id'),  (SELECT MAX(terminal_id)  FROM terminal));
SELECT setval(pg_get_serial_sequence('sube',      'sube_id'),      (SELECT MAX(sube_id)      FROM sube));
SELECT setval(pg_get_serial_sequence('otobus',    'otobus_id'),    (SELECT MAX(otobus_id)    FROM otobus));
SELECT setval(pg_get_serial_sequence('guzergah',  'guzergah_id'),  (SELECT MAX(guzergah_id)  FROM guzergah));
SELECT setval(pg_get_serial_sequence('siparis',   'siparis_id'),   (SELECT MAX(siparis_id)   FROM siparis));

-- ------------------------------------------------------------
-- Kontrol: örnek satışların hepsi bir sefere eşleşmiş olmalı
-- ------------------------------------------------------------
DO $$
BEGIN
    IF (SELECT COUNT(*) FROM bilet) <> 9 OR (SELECT COUNT(*) FROM odeme) <> 7 THEN
        RAISE EXCEPTION 'Seed: örnek biletler sefer planıyla eşleşmedi';
    END IF;
END
$$;
