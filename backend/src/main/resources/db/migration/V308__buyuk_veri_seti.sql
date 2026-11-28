-- ============================================================
-- V308: Büyük veri seti (81 il, ≥ 250.000 satır)
-- Furkan
-- ============================================================
-- Bağımlılık: V100–V307
-- Proje en az 250.000 satır veri barındırmalı. Bu migration V303'teki küçük
-- seed'e dokunmadan, onun üzerine tutarlı ve gerçekçi bir veri seti ekler:
--
--   * 81 il: eksik şehirler, her ile bir otogar ve bir şube, her yeni şubeye
--     bir gişe görevlisi (gise<plaka kodu>@otobus.test).
--   * Hatlar: her il ↔ İstanbul ve her il ↔ Ankara; ayrıca İzmir ↔ en yakın 12 il
--     ve her il ↔ en yakın komşu il. Her hat iki yönlü iki güzergahtır.
--     Mesafe = kuş uçuşu × 1,3; süre = 75 km/sa + her 250 km'de 20 dk mola.
--   * Seferler: CURRENT_DATE - 75 ile CURRENT_DATE + 45 arası her gün, her hatta
--     her yönde bir sefer (kalkış saati hatta göre 07:00–21:45).
--   * Otobüs ve personel hatta özeldir. Bir hattın 2m otobüsü dönüşümlü çalışır
--     (m = ⌈(süre + 2 sa) / 24 sa⌉): otobüs j, i ≡ j (mod 2m) günlerinde A→B,
--     i ≡ j + m günlerinde B→A sürer. Böylece aynı otobüs, muavin ya da şoför
--     çakışan iki seferde olmaz (SeferYonetimService'in çakışma kuralı).
--     Her otobüsün sabit bir muavini ve iki şoförü vardır; 5 saatten uzun
--     seferlere 2. şoför de atanır (V303 ile aynı kural).
--   * 20.000 müşteri (musteri00001@ornek.test …, şifre Test1234!).
--   * Satışlar: büyük şehir hatlarında daha çok; geçmiş seferlerde daha dolu,
--     ileri tarihli seferlerde kalkışa yaklaştıkça artar. Online / gişe
--     (gişe satışı kalkış şehrinin şubesine yazılır, yolcu üye olmayabilir),
--     tek yön / gidiş-dönüş (3 gün sonra dönüş), %6 iptal + iade kaydı,
--     seyahat edilmiş seferlerin bir kısmına değerlendirme.
--
-- Bütün kısıtlar ve trigger'lar (koltuk kontrolü, partial unique index,
-- değerlendirme kuralı, iptal/iade tarihi CHECK'leri) bu veri için de çalışır.
-- Tarihler migration'ın çalıştığı güne göre üretilir (V303 gibi).
-- Rastgelelik setseed ile sabitlenmiştir; her ortamda aynı dağılım oluşur.
-- ============================================================

-- Supabase'de postgres rolünün varsayılan statement_timeout'u (2 dk) toplu
-- eklemeler için kısa; yalnızca bu transaction için kaldırılır.
SET LOCAL statement_timeout = 0;
SELECT setseed(0.372);

-- ------------------------------------------------------------
-- 1. İller (plaka kodu, ad, yaklaşık koordinat, büyükşehir)
-- ------------------------------------------------------------
CREATE TEMP TABLE t_il (
    plaka   INT PRIMARY KEY,
    ad      VARCHAR(50) NOT NULL,
    enlem   DOUBLE PRECISION NOT NULL,
    boylam  DOUBLE PRECISION NOT NULL,
    buyuk   BOOLEAN NOT NULL DEFAULT false
) ON COMMIT DROP;

INSERT INTO t_il (plaka, ad, enlem, boylam) VALUES
    (1, 'Adana', 37.00, 35.32),          (2, 'Adıyaman', 37.76, 38.28),
    (3, 'Afyonkarahisar', 38.76, 30.54), (4, 'Ağrı', 39.72, 43.05),
    (5, 'Amasya', 40.65, 35.83),         (6, 'Ankara', 39.93, 32.86),
    (7, 'Antalya', 36.89, 30.71),        (8, 'Artvin', 41.18, 41.82),
    (9, 'Aydın', 37.85, 27.85),          (10, 'Balıkesir', 39.65, 27.88),
    (11, 'Bilecik', 40.14, 29.98),       (12, 'Bingöl', 38.88, 40.50),
    (13, 'Bitlis', 38.40, 42.11),        (14, 'Bolu', 40.73, 31.61),
    (15, 'Burdur', 37.72, 30.29),        (16, 'Bursa', 40.19, 29.06),
    (17, 'Çanakkale', 40.15, 26.41),     (18, 'Çankırı', 40.60, 33.62),
    (19, 'Çorum', 40.55, 34.95),         (20, 'Denizli', 37.78, 29.09),
    (21, 'Diyarbakır', 37.91, 40.24),    (22, 'Edirne', 41.68, 26.56),
    (23, 'Elazığ', 38.67, 39.22),        (24, 'Erzincan', 39.75, 39.49),
    (25, 'Erzurum', 39.90, 41.27),       (26, 'Eskişehir', 39.78, 30.52),
    (27, 'Gaziantep', 37.07, 37.38),     (28, 'Giresun', 40.91, 38.39),
    (29, 'Gümüşhane', 40.46, 39.48),     (30, 'Hakkari', 37.58, 43.74),
    (31, 'Hatay', 36.20, 36.16),         (32, 'Isparta', 37.76, 30.55),
    (33, 'Mersin', 36.81, 34.64),        (34, 'İstanbul', 41.01, 28.98),
    (35, 'İzmir', 38.42, 27.14),         (36, 'Kars', 40.60, 43.10),
    (37, 'Kastamonu', 41.38, 33.78),     (38, 'Kayseri', 38.73, 35.48),
    (39, 'Kırklareli', 41.73, 27.22),    (40, 'Kırşehir', 39.15, 34.16),
    (41, 'Kocaeli', 40.77, 29.92),       (42, 'Konya', 37.87, 32.48),
    (43, 'Kütahya', 39.42, 29.98),       (44, 'Malatya', 38.35, 38.31),
    (45, 'Manisa', 38.61, 27.43),        (46, 'Kahramanmaraş', 37.58, 36.94),
    (47, 'Mardin', 37.31, 40.74),        (48, 'Muğla', 37.22, 28.36),
    (49, 'Muş', 38.74, 41.49),           (50, 'Nevşehir', 38.62, 34.71),
    (51, 'Niğde', 37.97, 34.68),         (52, 'Ordu', 40.98, 37.88),
    (53, 'Rize', 41.02, 40.52),          (54, 'Sakarya', 40.69, 30.44),
    (55, 'Samsun', 41.29, 36.33),        (56, 'Siirt', 37.93, 41.94),
    (57, 'Sinop', 42.03, 35.15),         (58, 'Sivas', 39.75, 37.02),
    (59, 'Tekirdağ', 40.98, 27.51),      (60, 'Tokat', 40.31, 36.55),
    (61, 'Trabzon', 41.00, 39.72),       (62, 'Tunceli', 39.11, 39.55),
    (63, 'Şanlıurfa', 37.16, 38.79),     (64, 'Uşak', 38.68, 29.41),
    (65, 'Van', 38.49, 43.38),           (66, 'Yozgat', 39.82, 34.81),
    (67, 'Zonguldak', 41.45, 31.79),     (68, 'Aksaray', 38.37, 34.03),
    (69, 'Bayburt', 40.26, 40.23),       (70, 'Karaman', 37.18, 33.22),
    (71, 'Kırıkkale', 39.85, 33.51),     (72, 'Batman', 37.88, 41.13),
    (73, 'Şırnak', 37.52, 42.46),        (74, 'Bartın', 41.63, 32.34),
    (75, 'Ardahan', 41.11, 42.70),       (76, 'Iğdır', 39.92, 44.05),
    (77, 'Yalova', 40.65, 29.27),        (78, 'Karabük', 41.20, 32.62),
    (79, 'Kilis', 36.72, 37.12),         (80, 'Osmaniye', 37.07, 36.25),
    (81, 'Düzce', 40.84, 31.16);

UPDATE t_il SET buyuk = true
WHERE plaka IN (1, 6, 7, 16, 21, 27, 31, 33, 34, 35, 38, 41, 42, 45, 55, 63);

-- Ad listeleri (kullanıcı ve yolcu adları)
CREATE TEMP TABLE t_ad (dizi TEXT[], soyadlar TEXT[]) ON COMMIT DROP;
INSERT INTO t_ad VALUES (
    ARRAY['Ahmet','Mehmet','Mustafa','Ali','Hüseyin','Hasan','İbrahim','Murat','Ömer','Emre',
          'Yusuf','Burak','Can','Kerem','Eren','Fatma','Ayşe','Emine','Hatice','Zeynep',
          'Elif','Merve','Esra','Büşra','Selin','Deniz','Ebru','Gamze','Derya','Seda'],
    ARRAY['Yılmaz','Kaya','Demir','Şahin','Çelik','Yıldız','Yıldırım','Öztürk','Aydın','Özdemir',
          'Arslan','Doğan','Kılıç','Aslan','Çetin','Kara','Koç','Kurt','Özkan','Şimşek',
          'Polat','Korkmaz','Erdoğan','Güneş','Aksoy','Tekin','Bulut','Uçar','Karaca','Aktaş']);

-- ------------------------------------------------------------
-- 2. Şehir, otogar, şube
-- ------------------------------------------------------------
INSERT INTO sehir (sehir_adi)
SELECT ad FROM t_il ORDER BY plaka
ON CONFLICT (sehir_adi) DO NOTHING;

INSERT INTO terminal (sehir_id, terminal_adi)
SELECT sh.sehir_id, i.ad || ' Otogarı'
FROM t_il i
JOIN sehir sh ON sh.sehir_adi = i.ad
WHERE NOT EXISTS (SELECT 1 FROM terminal t WHERE t.sehir_id = sh.sehir_id)
ORDER BY i.plaka;

-- Her ilin ana otogarı: o şehirdeki en küçük terminal_id (İstanbul → Esenler)
CREATE TEMP TABLE t_il_terminal ON COMMIT DROP AS
SELECT i.*, sh.sehir_id,
       (SELECT MIN(t.terminal_id) FROM terminal t WHERE t.sehir_id = sh.sehir_id) AS terminal_id
FROM t_il i
JOIN sehir sh ON sh.sehir_adi = i.ad;

CREATE TEMP TABLE t_yeni_sube (sube_id INT, terminal_id INT) ON COMMIT DROP;
WITH yeni AS (
    INSERT INTO sube (terminal_id, sube_adi, telefon)
    SELECT it.terminal_id, it.ad || ' Otogar Şubesi',
           '0' || lpad((200 + it.plaka)::text, 3, '0') || '444' || lpad(it.plaka::text, 4, '0')
    FROM t_il_terminal it
    WHERE NOT EXISTS (SELECT 1 FROM sube s WHERE s.terminal_id = it.terminal_id)
    ORDER BY it.plaka
    RETURNING sube_id, terminal_id
)
INSERT INTO t_yeni_sube SELECT sube_id, terminal_id FROM yeni;

-- Kalkış şehrinin şubesi (gişe satışları buraya yazılır)
ALTER TABLE t_il_terminal ADD COLUMN sube_id INT;
UPDATE t_il_terminal it
SET sube_id = (SELECT MIN(s.sube_id) FROM sube s WHERE s.terminal_id = it.terminal_id);

-- Yeni şubelere birer gişe görevlisi
CREATE TEMP TABLE t_gise ON COMMIT DROP AS
SELECT ys.sube_id, it.plaka, nextval('kullanici_kullanici_id_seq')::int AS kullanici_id
FROM t_yeni_sube ys
JOIN t_il_terminal it ON it.terminal_id = ys.terminal_id
ORDER BY it.plaka;

INSERT INTO kullanici (kullanici_id, ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi)
SELECT g.kullanici_id,
       a.dizi[1 + (g.plaka * 7) % 30], a.soyadlar[1 + (g.plaka * 11) % 30],
       'gise' || lpad(g.plaka::text, 2, '0') || '@otobus.test',
       '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq',
       '0532' || lpad(g.kullanici_id::text, 7, '0'), 'PERSONEL'
FROM t_gise g CROSS JOIN t_ad a;
INSERT INTO personel (kullanici_id, sicil_no, ise_giris_tarihi, personel_tipi)
SELECT kullanici_id, 'P' || lpad(kullanici_id::text, 6, '0'), CURRENT_DATE - 400 - plaka * 3, 'GISE_GOREVLISI'
FROM t_gise;
INSERT INTO gise_gorevlisi (kullanici_id, sube_id)
SELECT kullanici_id, sube_id FROM t_gise;

-- ------------------------------------------------------------
-- 3. Hatlar (il çiftleri)
-- ------------------------------------------------------------
CREATE TEMP TABLE t_cift_ham (a INT, b INT) ON COMMIT DROP;

-- Her il ↔ İstanbul (34) ve Ankara (6)
INSERT INTO t_cift_ham SELECT 34, plaka FROM t_il WHERE plaka <> 34;
INSERT INTO t_cift_ham SELECT 6, plaka FROM t_il WHERE plaka NOT IN (6, 34);

-- Uzaklık (km, kuş uçuşu × 1,3)
CREATE TEMP TABLE t_uzaklik ON COMMIT DROP AS
SELECT x.plaka AS a, y.plaka AS b,
       ROUND(1.3 * 2 * 6371 * asin(sqrt(
           power(sin(radians(y.enlem - x.enlem) / 2), 2) +
           cos(radians(x.enlem)) * cos(radians(y.enlem)) * power(sin(radians(y.boylam - x.boylam) / 2), 2)
       )))::int AS km
FROM t_il x CROSS JOIN t_il y
WHERE x.plaka <> y.plaka;

-- İzmir ↔ en yakın 12 il
INSERT INTO t_cift_ham
SELECT 35, b FROM t_uzaklik WHERE a = 35 AND b NOT IN (6, 34) ORDER BY km LIMIT 12;

-- Her il ↔ en yakın komşusu (İstanbul/Ankara hatları zaten var)
INSERT INTO t_cift_ham
SELECT DISTINCT ON (u.a) u.a, u.b
FROM t_uzaklik u
WHERE u.a NOT IN (6, 34) AND u.b NOT IN (6, 34)
ORDER BY u.a, u.km;

CREATE TEMP TABLE t_cift ON COMMIT DROP AS
SELECT ROW_NUMBER() OVER (ORDER BY c.a, c.b)::int AS cift_no, c.a, c.b,
       GREATEST(u.km, 40) AS km,
       (ROUND((GREATEST(u.km, 40) / 75.0 * 60 + floor(GREATEST(u.km, 40) / 250.0) * 20) / 5) * 5)::int AS dakika
FROM (SELECT DISTINCT LEAST(a, b) AS a, GREATEST(a, b) AS b FROM t_cift_ham) c
JOIN t_uzaklik u ON u.a = c.a AND u.b = c.b;

ALTER TABLE t_cift
    ADD COLUMN m INT,
    ADD COLUMN saat_dk INT,
    ADD COLUMN fiyat NUMERIC(10,2),
    ADD COLUMN agirlik INT;
UPDATE t_cift c SET
    m       = CEIL((c.dakika + 120) / 1440.0)::int,
    saat_dk = 7 * 60 + ((c.cift_no * 53) % 60) * 15,                -- 07:00–21:45
    fiyat   = CEIL(c.km * 1.6 / 10) * 10,
    agirlik = 1 + (SELECT COUNT(*) FROM t_il i WHERE i.plaka IN (c.a, c.b) AND i.buyuk)::int;

-- Güzergahlar: yön 0 = a → b, yön 1 = b → a. Aynı terminaller arasında güzergah
-- varsa (V303) o kullanılır.
CREATE TEMP TABLE t_guz ON COMMIT DROP AS
SELECT c.cift_no, y.yon,
       CASE y.yon WHEN 0 THEN ka.terminal_id ELSE kb.terminal_id END AS kalkis_t,
       CASE y.yon WHEN 0 THEN kb.terminal_id ELSE ka.terminal_id END AS varis_t,
       CASE y.yon WHEN 0 THEN ka.ad || ' - ' || kb.ad ELSE kb.ad || ' - ' || ka.ad END AS ad,
       CASE y.yon WHEN 0 THEN ka.sube_id ELSE kb.sube_id END AS kalkis_sube,
       NULL::int AS guzergah_id
FROM t_cift c
JOIN t_il_terminal ka ON ka.plaka = c.a
JOIN t_il_terminal kb ON kb.plaka = c.b
CROSS JOIN (VALUES (0), (1)) AS y(yon);

UPDATE t_guz g
SET guzergah_id = (SELECT MIN(gz.guzergah_id) FROM guzergah gz
                   WHERE gz.kalkis_terminal_id = g.kalkis_t AND gz.varis_terminal_id = g.varis_t);
UPDATE t_guz SET guzergah_id = nextval('guzergah_guzergah_id_seq') WHERE guzergah_id IS NULL;

INSERT INTO guzergah (guzergah_id, guzergah_adi, kalkis_terminal_id, varis_terminal_id, tahmini_sure, mesafe_km)
SELECT g.guzergah_id, g.ad, g.kalkis_t, g.varis_t, c.dakika, c.km
FROM t_guz g
JOIN t_cift c ON c.cift_no = g.cift_no
WHERE NOT EXISTS (SELECT 1 FROM guzergah gz WHERE gz.guzergah_id = g.guzergah_id)
ORDER BY g.guzergah_id;

-- ------------------------------------------------------------
-- 4. Otobüsler, koltuklar ve personel (hatta özel)
-- ------------------------------------------------------------
CREATE TEMP TABLE t_otobus ON COMMIT DROP AS
SELECT c.cift_no, j,
       nextval('otobus_otobus_id_seq')::int AS otobus_id,
       CASE WHEN (c.cift_no + j) % 2 = 0 THEN '2+1' ELSE '2+2' END AS duzen
FROM t_cift c
CROSS JOIN LATERAL generate_series(0, 2 * c.m - 1) AS j
ORDER BY c.cift_no, j;

ALTER TABLE t_otobus
    ADD COLUMN muavin_id INT, ADD COLUMN sofor1_id INT, ADD COLUMN sofor2_id INT;
UPDATE t_otobus SET
    muavin_id = nextval('kullanici_kullanici_id_seq'),
    sofor1_id = nextval('kullanici_kullanici_id_seq'),
    sofor2_id = nextval('kullanici_kullanici_id_seq');

INSERT INTO otobus (otobus_id, plaka, model, koltuk_duzeni)
SELECT o.otobus_id,
       lpad(c.a::text, 2, '0') || ' BS ' || lpad(o.otobus_id::text, 4, '0'),
       (ARRAY['Mercedes-Benz Travego','Mercedes-Benz Tourismo','Neoplan Cityliner',
              'Temsa Maraton','Temsa Safir','MAN Lion''s Coach'])[1 + o.otobus_id % 6],
       o.duzen
FROM t_otobus o
JOIN t_cift c ON c.cift_no = o.cift_no
ORDER BY o.otobus_id;

-- 2+1: 39 koltuk (13 sıra), 2+2: 40 koltuk (10 sıra); V303 ile aynı düzen
INSERT INTO koltuk (otobus_id, koltuk_no, koltuk_tipi)
SELECT o.otobus_id, n,
       CASE WHEN o.duzen = '2+1' AND n % 3 = 1 THEN 'TEKLI' ELSE 'CIFTLI' END
FROM t_otobus o
CROSS JOIN LATERAL generate_series(1, CASE o.duzen WHEN '2+1' THEN 39 ELSE 40 END) AS n;

CREATE TEMP TABLE t_personel ON COMMIT DROP AS
SELECT muavin_id AS kullanici_id, 'MUAVIN' AS tip FROM t_otobus
UNION ALL SELECT sofor1_id, 'SOFOR' FROM t_otobus
UNION ALL SELECT sofor2_id, 'SOFOR' FROM t_otobus;

INSERT INTO kullanici (kullanici_id, ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi)
SELECT p.kullanici_id,
       a.dizi[1 + (p.kullanici_id * 7) % 15],              -- personel adları erkek adlarından
       a.soyadlar[1 + (p.kullanici_id * 13) % 30],
       lower(p.tip) || lpad(p.kullanici_id::text, 6, '0') || '@otobus.test',
       '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq',
       '0533' || lpad(p.kullanici_id::text, 7, '0'), 'PERSONEL'
FROM t_personel p CROSS JOIN t_ad a
ORDER BY p.kullanici_id;

INSERT INTO personel (kullanici_id, sicil_no, ise_giris_tarihi, personel_tipi)
SELECT kullanici_id, 'P' || lpad(kullanici_id::text, 6, '0'),
       CURRENT_DATE - 200 - (kullanici_id * 17) % 3000, tip
FROM t_personel
ORDER BY kullanici_id;

INSERT INTO muavin (kullanici_id) SELECT kullanici_id FROM t_personel WHERE tip = 'MUAVIN';
INSERT INTO sofor (kullanici_id, ehliyet_sinifi, src_belge_no)
SELECT kullanici_id, 'D', 'SRC2-' || lpad(kullanici_id::text, 7, '0')
FROM t_personel WHERE tip = 'SOFOR';

-- ------------------------------------------------------------
-- 5. Seferler ve şoför atamaları
-- ------------------------------------------------------------
-- Gün i = 0 … 120 (CURRENT_DATE - 75 … CURRENT_DATE + 45)
CREATE TEMP TABLE t_sefer ON COMMIT DROP AS
SELECT nextval('sefer_sefer_id_seq')::int AS sefer_id,
       c.cift_no, g.yon, d.i,
       g.guzergah_id, g.kalkis_sube,
       o.otobus_id, o.muavin_id, o.sofor1_id, o.sofor2_id,
       CASE o.duzen WHEN '2+1' THEN 39 ELSE 40 END AS koltuk,
       (CURRENT_DATE - 75 + d.i) + make_interval(mins => c.saat_dk) AS kalkis,
       c.dakika, c.fiyat, c.agirlik,
       CASE WHEN random() < 0.004 THEN 'IPTAL' ELSE 'AKTIF' END AS durum
FROM t_cift c
CROSS JOIN generate_series(0, 120) AS d(i)
CROSS JOIN (VALUES (0), (1)) AS y(yon)
JOIN t_guz g ON g.cift_no = c.cift_no AND g.yon = y.yon
JOIN t_otobus o ON o.cift_no = c.cift_no
               AND o.j = CASE y.yon WHEN 0 THEN d.i % (2 * c.m) ELSE (d.i + c.m) % (2 * c.m) END
ORDER BY d.i, c.cift_no, y.yon;

CREATE INDEX ON t_sefer (cift_no, yon, i);

INSERT INTO sefer (sefer_id, guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat, sefer_durumu)
SELECT sefer_id, guzergah_id, otobus_id, muavin_id, kalkis, fiyat, durum
FROM t_sefer
ORDER BY sefer_id;

INSERT INTO sefer_sofor (sefer_id, sofor_id, surus_sirasi)
SELECT sefer_id, sofor1_id, 1 FROM t_sefer
UNION ALL
SELECT sefer_id, sofor2_id, 2 FROM t_sefer WHERE dakika >= 300;

-- ------------------------------------------------------------
-- 6. Müşteriler
-- ------------------------------------------------------------
CREATE TEMP TABLE t_musteri ON COMMIT DROP AS
SELECT n AS sira, nextval('kullanici_kullanici_id_seq')::int AS kullanici_id
FROM generate_series(1, 20000) AS n
ORDER BY n;
ALTER TABLE t_musteri ADD PRIMARY KEY (sira);   -- rastgele müşteri seçimi sira ile yapılır

INSERT INTO kullanici (kullanici_id, ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi)
SELECT m.kullanici_id,
       a.dizi[1 + (m.sira * 7) % 30], a.soyadlar[1 + (m.sira * 13 + m.sira / 30) % 30],
       'musteri' || lpad(m.sira::text, 5, '0') || '@ornek.test',
       '$2a$10$BwyRsPmrXcGBHEXPjtl3we3i7kWp680WiuoVmZdCs1bld6cWX.HPq',
       CASE WHEN m.sira % 9 = 0 THEN NULL ELSE '0555' || lpad(m.sira::text, 7, '0') END,
       'MUSTERI'
FROM t_musteri m CROSS JOIN t_ad a
ORDER BY m.kullanici_id;

INSERT INTO musteri (kullanici_id) SELECT kullanici_id FROM t_musteri ORDER BY kullanici_id;

-- ------------------------------------------------------------
-- 7. Tek yön siparişler
-- ------------------------------------------------------------
-- Koltuk 1 … (koltuk - 4) tek yön siparişlere, son 4 koltuk gidiş-dönüşlere ayrılır;
-- böylece aynı seferde aynı koltuk iki aktif bilete düşmez.
CREATE TEMP TABLE t_simdi ON COMMIT DROP AS
SELECT (now() AT TIME ZONE 'Europe/Istanbul')::timestamp AS simdi;

CREATE TEMP TABLE t_siparis_ham ON COMMIT DROP AS
SELECT s.sefer_id, s.koltuk, s.kalkis, s.fiyat, s.kalkis_sube, s.kalkis < t.simdi AS gecmis, n.k,
       CASE WHEN r.r1 < 0.6 THEN 1 WHEN r.r1 < 0.9 THEN 2 ELSE 3 END AS adet,
       r.r2, r.r3, r.r4, r.r5, r.r6
FROM t_sefer s
CROSS JOIN t_simdi t
CROSS JOIN LATERAL generate_series(1,
    CASE
        WHEN s.kalkis < t.simdi THEN floor(s.agirlik * (0.5 + random() * 2.2))::int
        -- ileri tarihli: kalkışa yaklaştıkça daha çok satılmış
        ELSE floor(s.agirlik * random() * 2.0 * GREATEST(0, 1 - EXTRACT(EPOCH FROM s.kalkis - t.simdi) / 86400.0 / 45))::int
    END) AS n(k)
CROSS JOIN LATERAL (SELECT random() AS r1, random() AS r2, random() AS r3, random() AS r4,
                           random() AS r5, random() AS r6 WHERE n.k > 0) r
WHERE s.durum = 'AKTIF';

CREATE TEMP TABLE t_siparis ON COMMIT DROP AS
SELECT h.*,
       SUM(h.adet) OVER (PARTITION BY h.sefer_id ORDER BY h.k) - h.adet AS onceki,
       (h.sefer_id * 7) % (h.koltuk - 4) AS baslangic     -- seferin ilk satılan koltuğu (sefere sabit)
FROM t_siparis_ham h;

-- Koltuk payını aşanlar atılır
DELETE FROM t_siparis WHERE onceki + adet > koltuk - 4;

ALTER TABLE t_siparis
    ADD COLUMN siparis_id INT, ADD COLUMN kanal VARCHAR(10), ADD COLUMN musteri_id INT,
    ADD COLUMN siparis_tarihi TIMESTAMP, ADD COLUMN iptal BOOLEAN, ADD COLUMN iptal_tarihi TIMESTAMP,
    ADD COLUMN odeme_yontemi VARCHAR(15);

UPDATE t_siparis s SET
    siparis_id = nextval('siparis_siparis_id_seq'),
    kanal      = CASE WHEN s.r2 < 0.25 THEN 'GISE' ELSE 'ONLINE' END;

UPDATE t_siparis s SET
    -- Gişede satışların %60'ı üye olmayan yolcuya
    musteri_id = CASE WHEN s.kanal = 'GISE' AND s.r3 < 0.6 THEN NULL
                      ELSE (SELECT m.kullanici_id FROM t_musteri m
                            WHERE m.sira = 1 + floor(s.r4 * 20000)::int) END,
    siparis_tarihi = date_trunc('minute', CASE
        WHEN s.gecmis THEN s.kalkis - interval '2 hours' - s.r5 * interval '20 days'
        ELSE LEAST(s.kalkis - interval '2 hours', (SELECT simdi FROM t_simdi)) - s.r5 * interval '15 days'
    END),
    odeme_yontemi = CASE WHEN s.kanal = 'GISE' AND s.r3 < 0.6 THEN 'NAKIT'
                         WHEN s.kanal = 'GISE' AND s.r5 < 0.3 THEN 'NAKIT'
                         ELSE 'KREDI_KARTI' END,
    iptal = random() < 0.06;

-- İptal zamanı: sipariş ile min(kalkış - 3 sa, şimdi) arasında
UPDATE t_siparis s SET
    iptal_tarihi = s.siparis_tarihi + (GREATEST(LEAST(s.kalkis - interval '3 hours', (SELECT simdi FROM t_simdi))
                                                - s.siparis_tarihi, interval '0') * s.r2)
WHERE s.iptal;

INSERT INTO siparis (siparis_id, musteri_id, siparis_tarihi, siparis_durumu, iptal_tarihi)
SELECT siparis_id, musteri_id, siparis_tarihi,
       CASE WHEN iptal THEN 'IPTAL' ELSE 'AKTIF' END, iptal_tarihi
FROM t_siparis
ORDER BY siparis_id;

INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc, cinsiyet,
                   bilet_fiyati, satis_kanali, bilet_durumu)
SELECT s.siparis_id, s.sefer_id,
       ((s.baslangic + s.onceki + t - 1) % (s.koltuk - 4)) + 1,
       CASE WHEN s.kanal = 'GISE' THEN s.kalkis_sube END,
       a.dizi[1 + (s.siparis_id * 7 + t * 3) % 30] || ' ' || a.soyadlar[1 + (s.siparis_id * 11 + t) % 30],
       '1' || lpad(((s.siparis_id::bigint * 7919 + t * 104729) % 10000000000)::text, 10, '0'),
       CASE WHEN (1 + (s.siparis_id * 7 + t * 3) % 30) > 15 THEN 'K' ELSE 'E' END,
       s.fiyat, s.kanal,
       CASE WHEN s.iptal THEN 'IPTAL' ELSE 'AKTIF' END
FROM t_siparis s
CROSS JOIN LATERAL generate_series(1, s.adet) AS t
CROSS JOIN t_ad a
ORDER BY s.siparis_id, t;

INSERT INTO odeme (siparis_id, tutar, odeme_yontemi, odeme_durumu, iade_tarihi)
SELECT siparis_id, fiyat * adet, odeme_yontemi,
       CASE WHEN iptal THEN 'IADE_EDILDI' ELSE 'BASARILI' END, iptal_tarihi
FROM t_siparis
ORDER BY siparis_id;

-- ------------------------------------------------------------
-- 8. Gidiş-dönüş siparişler (dönüş 3 gün sonra, aynı hat ters yön)
-- ------------------------------------------------------------
-- Gidiş koltukları: son iki koltuk (koltuk, koltuk-1); dönüş: (koltuk-2, koltuk-3).
-- Bir sefer en fazla bir siparişin gidişi ve bir siparişin dönüşü olur.
CREATE TEMP TABLE t_gd ON COMMIT DROP AS
SELECT nextval('siparis_siparis_id_seq')::int AS siparis_id,
       g.sefer_id AS gidis_id, d.sefer_id AS donus_id,
       g.koltuk AS gidis_koltuk, d.koltuk AS donus_koltuk,
       g.kalkis AS gidis_kalkis, g.fiyat,
       CASE WHEN random() < 0.7 THEN 1 ELSE 2 END AS adet,
       1 + floor(random() * 20000)::int AS musteri_sira,
       random() AS r1, random() < 0.06 AS iptal
FROM t_sefer g
JOIN t_sefer d ON d.cift_no = g.cift_no AND d.yon = 1 - g.yon AND d.i = g.i + 3
WHERE g.durum = 'AKTIF' AND d.durum = 'AKTIF'
  AND random() < 0.15 * g.agirlik;

ALTER TABLE t_gd ADD COLUMN siparis_tarihi TIMESTAMP, ADD COLUMN iptal_tarihi TIMESTAMP,
                 ADD COLUMN musteri_id INT;
UPDATE t_gd g SET musteri_id = m.kullanici_id FROM t_musteri m WHERE m.sira = g.musteri_sira;
UPDATE t_gd SET siparis_tarihi = date_trunc('minute',
    LEAST(gidis_kalkis - interval '2 hours', (SELECT simdi FROM t_simdi)) - r1 * interval '15 days');
UPDATE t_gd SET iptal_tarihi = siparis_tarihi
    + GREATEST(LEAST(gidis_kalkis - interval '3 hours', (SELECT simdi FROM t_simdi)) - siparis_tarihi, interval '0') * r1
WHERE iptal;

INSERT INTO siparis (siparis_id, musteri_id, siparis_tarihi, siparis_durumu, iptal_tarihi)
SELECT siparis_id, musteri_id, siparis_tarihi, CASE WHEN iptal THEN 'IPTAL' ELSE 'AKTIF' END, iptal_tarihi
FROM t_gd
ORDER BY siparis_id;

INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc, cinsiyet,
                   bilet_fiyati, satis_kanali, bilet_durumu)
SELECT g.siparis_id, b.sefer_id, b.koltuk_no, NULL,
       a.dizi[1 + (g.siparis_id * 7 + t * 3) % 30] || ' ' || a.soyadlar[1 + (g.siparis_id * 11 + t) % 30],
       '2' || lpad(((g.siparis_id::bigint * 7919 + t * 104729) % 10000000000)::text, 10, '0'),
       CASE WHEN (1 + (g.siparis_id * 7 + t * 3) % 30) > 15 THEN 'K' ELSE 'E' END,
       g.fiyat, 'ONLINE', CASE WHEN g.iptal THEN 'IPTAL' ELSE 'AKTIF' END
FROM t_gd g
CROSS JOIN LATERAL generate_series(1, g.adet) AS t
CROSS JOIN LATERAL (VALUES (g.gidis_id, g.gidis_koltuk - t + 1),
                           (g.donus_id, g.donus_koltuk - 2 - t + 1)) AS b(sefer_id, koltuk_no)
CROSS JOIN t_ad a
ORDER BY g.siparis_id, b.sefer_id, t;

INSERT INTO odeme (siparis_id, tutar, odeme_yontemi, odeme_durumu, iade_tarihi)
SELECT siparis_id, fiyat * adet * 2, 'KREDI_KARTI',
       CASE WHEN iptal THEN 'IADE_EDILDI' ELSE 'BASARILI' END, iptal_tarihi
FROM t_gd
ORDER BY siparis_id;

-- ------------------------------------------------------------
-- 9. Değerlendirmeler (seyahat edilmiş seferlerin bir kısmı)
-- ------------------------------------------------------------
-- fn_degerlendirme_kontrol trigger'ı her satırda kuralı yeniden doğrular.
INSERT INTO degerlendirme (musteri_id, sefer_id, puan, yorum, degerlendirme_tarihi)
SELECT x.musteri_id, x.sefer_id,
       CASE WHEN x.p < 0.40 THEN 5 WHEN x.p < 0.70 THEN 4 WHEN x.p < 0.85 THEN 3 WHEN x.p < 0.95 THEN 2 ELSE 1 END,
       CASE WHEN x.r < 0.5 THEN NULL ELSE (CASE
           CASE WHEN x.p < 0.40 THEN 5 WHEN x.p < 0.70 THEN 4 WHEN x.p < 0.85 THEN 3 WHEN x.p < 0.95 THEN 2 ELSE 1 END
           WHEN 5 THEN ARRAY['Çok rahat bir yolculuktu.', 'Zamanında kalktı, personel çok ilgiliydi.', 'Koltuklar rahat, ikram güzeldi.']
           WHEN 4 THEN ARRAY['Genel olarak iyiydi.', 'Mola biraz uzun sürdü ama memnunum.', 'Temiz ve konforlu.']
           WHEN 3 THEN ARRAY['İdare eder.', 'Klima iyi çalışmıyordu.', 'Biraz gecikmeli vardık.']
           WHEN 2 THEN ARRAY['Koltuklar rahatsızdı.', 'Gecikme oldu, bilgi verilmedi.', 'Temizlik yetersizdi.']
           ELSE ARRAY['Çok geç kalktı.', 'Memnun kalmadım.', 'Bir daha tercih etmem.']
       END)[1 + floor(x.r * 6)::int % 3] END,
       LEAST(x.kalkis + interval '6 hours' + x.r * interval '3 days', (SELECT simdi FROM t_simdi))
FROM (
    SELECT DISTINCT ON (sp.musteri_id, b.sefer_id)
           sp.musteri_id, b.sefer_id, s.kalkis_zamani AS kalkis, random() AS r, random() AS p
    FROM bilet b
    JOIN siparis sp ON sp.siparis_id = b.siparis_id
    JOIN sefer s    ON s.sefer_id    = b.sefer_id
    WHERE sp.siparis_id >= (SELECT MIN(siparis_id) FROM t_siparis)
      AND sp.musteri_id IS NOT NULL
      AND b.bilet_durumu = 'AKTIF'
      AND s.sefer_durumu = 'AKTIF'
      AND s.kalkis_zamani < (SELECT simdi FROM t_simdi) - interval '6 hours'
    ORDER BY sp.musteri_id, b.sefer_id
) x
WHERE x.r < 0.35
ON CONFLICT (musteri_id, sefer_id) DO NOTHING;

-- ------------------------------------------------------------
-- 10. Kontrol: veritabanı en az 250.000 satır içermeli
-- ------------------------------------------------------------
DO $$
DECLARE
    toplam BIGINT;
BEGIN
    SELECT (SELECT COUNT(*) FROM kullanici) + (SELECT COUNT(*) FROM musteri) + (SELECT COUNT(*) FROM personel)
         + (SELECT COUNT(*) FROM sofor) + (SELECT COUNT(*) FROM muavin) + (SELECT COUNT(*) FROM gise_gorevlisi)
         + (SELECT COUNT(*) FROM yonetici) + (SELECT COUNT(*) FROM sehir) + (SELECT COUNT(*) FROM terminal)
         + (SELECT COUNT(*) FROM sube) + (SELECT COUNT(*) FROM otobus) + (SELECT COUNT(*) FROM koltuk)
         + (SELECT COUNT(*) FROM guzergah) + (SELECT COUNT(*) FROM sefer) + (SELECT COUNT(*) FROM sefer_sofor)
         + (SELECT COUNT(*) FROM siparis) + (SELECT COUNT(*) FROM odeme) + (SELECT COUNT(*) FROM bilet)
         + (SELECT COUNT(*) FROM degerlendirme)
    INTO toplam;
    IF toplam < 250000 THEN
        RAISE EXCEPTION 'V308: toplam satır sayısı % (en az 250.000 olmalı)', toplam;
    END IF;
    RAISE NOTICE 'V308: toplam satır sayısı %', toplam;
END
$$;

ANALYZE;
