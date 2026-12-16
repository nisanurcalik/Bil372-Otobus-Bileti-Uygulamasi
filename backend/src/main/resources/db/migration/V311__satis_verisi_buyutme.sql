-- ============================================================
-- V311: Satış verisinin büyütülmesi (sipariş, ödeme, bilet ≥ 250.000)
-- ============================================================
-- Bağımlılık: V100–V310
-- V308 veritabanını toplamda 250.000 satırın üzerine çıkardı, ama ana işlem
-- tablolarının hiçbiri tek başına 250.000'e ulaşmadı (bilet ≈ 194 bin,
-- sipariş ≈ 118 bin). Bu migration mevcut seferlere ek satış üreterek sipariş
-- ve ödemeyi 250.000'in, bileti 400.000'in üzerine çıkarır. Yeni sefer,
-- kullanıcı ya da altyapı kaydı eklemez.
--
--   * Her AKTIF sefere, o seferde zaten var olan sipariş sayısıyla orantılı yeni
--     sipariş eklenir. Böylece V308'in dağılımı korunur: büyük şehir hatları ve
--     geçmiş seferler daha dolu, ileri tarihli seferler kalkışa yaklaştıkça dolar.
--   * Koltuklar seferin otobüsündeki boş koltuklardan atanır; aktif bileti olan
--     koltuk atlanır. Bir ayağına koltuk kalmayan sipariş hiç oluşturulmaz.
--   * Siparişlerin %10'u gidiş-dönüştür (dönüş 3 gün sonra, aynı hat ters yön,
--     online ve üye), %6'sı iptal + iade edilmiştir. Gişe satışları kalkış
--     şehrinin şubesine yazılır, yolcu üye olmayabilir.
--   * Müşteriler V308'in 20.000 müşterisi arasından seçilir.
--   * Seyahat edilmiş seferlerin bir kısmına değerlendirme eklenir.
--
-- Tüm kayıtlar INSERT ... SELECT ile toplu eklenir; kısıtlar ve trigger'lar
-- (koltuk kontrolü, partial unique index, değerlendirme kuralı, iptal/iade
-- CHECK'leri) bu veri için de çalışır. Rastgelelik setseed ile sabitlenmiştir.
-- ============================================================

SET LOCAL statement_timeout = 0;
SELECT setseed(0.311);

CREATE TEMP TABLE t_simdi ON COMMIT DROP AS
SELECT (now() AT TIME ZONE 'Europe/Istanbul')::timestamp AS simdi;

-- Ad listeleri (yolcu adları; V308 ile aynı)
CREATE TEMP TABLE t_ad (dizi TEXT[], soyadlar TEXT[]) ON COMMIT DROP;
INSERT INTO t_ad VALUES (
    ARRAY['Ahmet','Mehmet','Mustafa','Ali','Hüseyin','Hasan','İbrahim','Murat','Ömer','Emre',
          'Yusuf','Burak','Can','Kerem','Eren','Fatma','Ayşe','Emine','Hatice','Zeynep',
          'Elif','Merve','Esra','Büşra','Selin','Deniz','Ebru','Gamze','Derya','Seda'],
    ARRAY['Yılmaz','Kaya','Demir','Şahin','Çelik','Yıldız','Yıldırım','Öztürk','Aydın','Özdemir',
          'Arslan','Doğan','Kılıç','Aslan','Çetin','Kara','Koç','Kurt','Özkan','Şimşek',
          'Polat','Korkmaz','Erdoğan','Güneş','Aksoy','Tekin','Bulut','Uçar','Karaca','Aktaş']);

-- ------------------------------------------------------------
-- 1. Seferler ve mevcut satış yoğunluğu
-- ------------------------------------------------------------
CREATE TEMP TABLE t_sefer ON COMMIT DROP AS
SELECT s.sefer_id, s.otobus_id, s.kalkis_zamani AS kalkis, s.taban_fiyat AS fiyat,
       g.kalkis_terminal_id, g.varis_terminal_id,
       (SELECT MIN(sb.sube_id) FROM sube sb WHERE sb.terminal_id = g.kalkis_terminal_id) AS kalkis_sube,
       COALESCE(x.siparis_sayisi, 0) AS taban
FROM sefer s
JOIN guzergah g ON g.guzergah_id = s.guzergah_id
LEFT JOIN (SELECT sefer_id, COUNT(DISTINCT siparis_id)::int AS siparis_sayisi
           FROM bilet GROUP BY sefer_id) x ON x.sefer_id = s.sefer_id
WHERE s.sefer_durumu = 'AKTIF';
ALTER TABLE t_sefer ADD PRIMARY KEY (sefer_id);
ANALYZE t_sefer;

-- Hedef: yaklaşık 160.000 yeni sipariş, mevcut siparişlerle orantılı dağıtılır
CREATE TEMP TABLE t_oran ON COMMIT DROP AS
SELECT COALESCE(160000.0 / NULLIF(SUM(taban), 0), 0) AS k FROM t_sefer;

-- Gidiş-dönüş eşleşmesi: aynı hat ters yön, 3 gün sonraki sefer
CREATE TEMP TABLE t_donus ON COMMIT DROP AS
SELECT g.sefer_id AS gidis_id, MIN(d.sefer_id) AS donus_id
FROM t_sefer g
JOIN t_sefer d ON d.kalkis_terminal_id = g.varis_terminal_id
              AND d.varis_terminal_id  = g.kalkis_terminal_id
              AND d.kalkis::date       = g.kalkis::date + 3
GROUP BY g.sefer_id;
ALTER TABLE t_donus ADD PRIMARY KEY (gidis_id);

-- ------------------------------------------------------------
-- 2. Sipariş taslakları
-- ------------------------------------------------------------
-- floor(x + random()) beklenen değeri tam x olan bir tamsayı verir
CREATE TEMP TABLE t_siparis ON COMMIT DROP AS
SELECT ROW_NUMBER() OVER (ORDER BY s.sefer_id, n.k)::int AS no,
       s.sefer_id, s.kalkis, s.kalkis_sube, s.kalkis < t.simdi AS gecmis,
       r.r1, r.r2, r.r3, r.r4, r.r5, r.r6
FROM t_sefer s
CROSS JOIN t_oran o
CROSS JOIN t_simdi t
CROSS JOIN LATERAL generate_series(1, floor(s.taban * o.k * (0.6 + random() * 0.8) + random())::int) AS n(k)
CROSS JOIN LATERAL (SELECT random() AS r1, random() AS r2, random() AS r3, random() AS r4,
                           random() AS r5, random() AS r6 WHERE n.k > 0) r;
ALTER TABLE t_siparis ADD PRIMARY KEY (no);

ALTER TABLE t_siparis
    ADD COLUMN donus_id INT, ADD COLUMN adet INT, ADD COLUMN kanal VARCHAR(10),
    ADD COLUMN siparis_id INT, ADD COLUMN musteri_id INT, ADD COLUMN siparis_tarihi TIMESTAMP,
    ADD COLUMN odeme_yontemi VARCHAR(15), ADD COLUMN iptal BOOLEAN, ADD COLUMN iptal_tarihi TIMESTAMP;

UPDATE t_siparis s SET donus_id = d.donus_id
FROM t_donus d
WHERE d.gidis_id = s.sefer_id AND s.r6 < 0.10;

UPDATE t_siparis SET
    adet  = CASE WHEN donus_id IS NOT NULL THEN (CASE WHEN r1 < 0.7 THEN 1 ELSE 2 END)
                 WHEN r1 < 0.6 THEN 1 WHEN r1 < 0.9 THEN 2 ELSE 3 END,
    kanal = CASE WHEN donus_id IS NULL AND kalkis_sube IS NOT NULL AND r2 < 0.25 THEN 'GISE'
                 ELSE 'ONLINE' END;
ANALYZE t_siparis;

-- ------------------------------------------------------------
-- 3. Koltuk ataması
-- ------------------------------------------------------------
-- Her bilet bir "ayak"tır: (sipariş, sefer, yolcu). Gidiş-dönüşte iki ayak vardır.
CREATE TEMP TABLE t_bacak ON COMMIT DROP AS
SELECT x.no, x.sefer_id, x.yolcu, x.fiyat,
       ROW_NUMBER() OVER (PARTITION BY x.sefer_id ORDER BY x.no, x.yolcu)::int AS sira
FROM (
    SELECT s.no, s.sefer_id, y AS yolcu, g.fiyat
    FROM t_siparis s
    JOIN t_sefer g ON g.sefer_id = s.sefer_id
    CROSS JOIN LATERAL generate_series(1, s.adet) AS y
    UNION ALL
    SELECT s.no, s.donus_id, y, d.fiyat
    FROM t_siparis s
    JOIN t_sefer d ON d.sefer_id = s.donus_id
    CROSS JOIN LATERAL generate_series(1, s.adet) AS y
) x;
ANALYZE t_bacak;

-- Seferlerin boş koltukları (aktif bileti olan koltuk dolu sayılır), sefere göre
-- dağınık bir sırayla numaralanır
CREATE TEMP TABLE t_bos ON COMMIT DROP AS
SELECT s.sefer_id, k.koltuk_no,
       ROW_NUMBER() OVER (PARTITION BY s.sefer_id
                          ORDER BY (k.koltuk_no * 17 + s.sefer_id) % 41, k.koltuk_no)::int AS sira
FROM t_sefer s
JOIN koltuk k ON k.otobus_id = s.otobus_id
WHERE s.sefer_id IN (SELECT DISTINCT sefer_id FROM t_bacak)
  AND NOT EXISTS (SELECT 1 FROM bilet b
                  WHERE b.sefer_id = s.sefer_id AND b.koltuk_no = k.koltuk_no
                    AND b.bilet_durumu <> 'IPTAL');
ANALYZE t_bos;

-- Seferdeki n. ayak, seferin n. boş koltuğunu alır; aynı koltuk iki ayağa düşmez
ALTER TABLE t_bacak ADD COLUMN koltuk_no INT;
UPDATE t_bacak b SET koltuk_no = f.koltuk_no
FROM t_bos f
WHERE f.sefer_id = b.sefer_id AND f.sira = b.sira;

-- Bir ayağına koltuk kalmayan sipariş tümüyle atılır
DELETE FROM t_siparis s
WHERE EXISTS (SELECT 1 FROM t_bacak b WHERE b.no = s.no AND b.koltuk_no IS NULL);
DELETE FROM t_bacak b
WHERE NOT EXISTS (SELECT 1 FROM t_siparis s WHERE s.no = b.no);

-- ------------------------------------------------------------
-- 4. Sipariş bilgileri
-- ------------------------------------------------------------
CREATE TEMP TABLE t_id ON COMMIT DROP AS
SELECT no, nextval('siparis_siparis_id_seq')::int AS siparis_id
FROM (SELECT no FROM t_siparis ORDER BY no) x;
UPDATE t_siparis s SET siparis_id = i.siparis_id FROM t_id i WHERE i.no = s.no;

CREATE TEMP TABLE t_musteri ON COMMIT DROP AS
SELECT ROW_NUMBER() OVER (ORDER BY m.kullanici_id)::int AS sira, m.kullanici_id
FROM musteri m
JOIN kullanici k ON k.kullanici_id = m.kullanici_id
WHERE k.eposta LIKE 'musteri%@ornek.test';
ALTER TABLE t_musteri ADD PRIMARY KEY (sira);

UPDATE t_siparis s SET
    -- Gişede satışların %60'ı üye olmayan yolcuya
    musteri_id = CASE WHEN s.kanal = 'GISE' AND s.r3 < 0.6 THEN NULL
                      ELSE (SELECT m.kullanici_id FROM t_musteri m
                            WHERE m.sira = 1 + floor(s.r4 * (SELECT COUNT(*) FROM t_musteri))::int) END,
    siparis_tarihi = date_trunc('minute', CASE
        WHEN s.gecmis THEN s.kalkis - interval '2 hours' - s.r5 * interval '20 days'
        ELSE LEAST(s.kalkis - interval '2 hours', (SELECT simdi FROM t_simdi)) - s.r5 * interval '15 days'
    END),
    odeme_yontemi = CASE WHEN s.kanal = 'GISE' AND s.r3 < 0.6 THEN 'NAKIT'
                         WHEN s.kanal = 'GISE' AND s.r5 < 0.3 THEN 'NAKIT'
                         ELSE 'KREDI_KARTI' END,
    iptal = random() < 0.06;

-- İptal zamanı: sipariş ile min(ilk kalkış - 3 sa, şimdi) arasında
UPDATE t_siparis s SET
    iptal_tarihi = s.siparis_tarihi + (GREATEST(LEAST(s.kalkis - interval '3 hours', (SELECT simdi FROM t_simdi))
                                                - s.siparis_tarihi, interval '0') * s.r2)
WHERE s.iptal;

-- ------------------------------------------------------------
-- 5. Toplu ekleme: sipariş, bilet, ödeme
-- ------------------------------------------------------------
INSERT INTO siparis (siparis_id, musteri_id, siparis_tarihi, siparis_durumu, iptal_tarihi)
SELECT siparis_id, musteri_id, siparis_tarihi,
       CASE WHEN iptal THEN 'IPTAL' ELSE 'AKTIF' END, iptal_tarihi
FROM t_siparis
ORDER BY siparis_id;

INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc, cinsiyet,
                   bilet_fiyati, satis_kanali, bilet_durumu)
SELECT s.siparis_id, b.sefer_id, b.koltuk_no,
       CASE WHEN s.kanal = 'GISE' THEN s.kalkis_sube END,
       a.dizi[1 + (s.siparis_id * 7 + b.yolcu * 3) % 30] || ' ' || a.soyadlar[1 + (s.siparis_id * 11 + b.yolcu) % 30],
       '3' || lpad(((s.siparis_id::bigint * 7919 + b.yolcu * 104729) % 10000000000)::text, 10, '0'),
       CASE WHEN (1 + (s.siparis_id * 7 + b.yolcu * 3) % 30) > 15 THEN 'K' ELSE 'E' END,
       b.fiyat, s.kanal,
       CASE WHEN s.iptal THEN 'IPTAL' ELSE 'AKTIF' END
FROM t_bacak b
JOIN t_siparis s ON s.no = b.no
CROSS JOIN t_ad a
ORDER BY s.siparis_id, b.sefer_id, b.yolcu;

-- Ödeme tutarı siparişin bilet fiyatları toplamıdır
INSERT INTO odeme (siparis_id, tutar, odeme_yontemi, odeme_durumu, iade_tarihi)
SELECT s.siparis_id, t.tutar, s.odeme_yontemi,
       CASE WHEN s.iptal THEN 'IADE_EDILDI' ELSE 'BASARILI' END, s.iptal_tarihi
FROM t_siparis s
JOIN (SELECT no, SUM(fiyat) AS tutar FROM t_bacak GROUP BY no) t ON t.no = s.no
ORDER BY s.siparis_id;

-- ------------------------------------------------------------
-- 6. Değerlendirmeler (yeni siparişlerle seyahat edilmiş seferlerin bir kısmı)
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
-- 7. Kontrol: ana işlem tablolarının her biri en az 250.000 satır
-- ------------------------------------------------------------
DO $$
DECLARE
    n_siparis BIGINT;
    n_odeme   BIGINT;
    n_bilet   BIGINT;
BEGIN
    SELECT COUNT(*) INTO n_siparis FROM siparis;
    SELECT COUNT(*) INTO n_odeme   FROM odeme;
    SELECT COUNT(*) INTO n_bilet   FROM bilet;
    IF LEAST(n_siparis, n_odeme, n_bilet) < 250000 THEN
        RAISE EXCEPTION 'V311: siparis %, odeme %, bilet % (her biri en az 250.000 olmali)',
            n_siparis, n_odeme, n_bilet;
    END IF;
    RAISE NOTICE 'V311: siparis %, odeme %, bilet %', n_siparis, n_odeme, n_bilet;
END
$$;

ANALYZE;
