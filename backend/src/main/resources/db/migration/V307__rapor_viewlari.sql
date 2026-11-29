-- ============================================================
-- V307: Rapor view'ları (yönetici raporları)
-- Furkan – Hafta 5
-- ============================================================
-- Bağımlılık: V200, V300, V302, V306
-- Kapsam 29–33: sefer doluluk oranları, aylık ciro, en popüler güzergahlar,
-- şube bazlı satışlar, sefer bazlı ortalama puan.
--
-- Derived attribute'lar (doluluk_orani, ciro) tablolarda saklanmaz, burada hesaplanır.
-- Satış sayımı kuralları (bütün raporlarda aynı):
--   satılan bilet  = bilet_durumu = 'AKTIF'
--   ciro           = aktif biletlerin bilet_fiyati toplamı (iade edilenler düşülmüş, net)
--   iade           = iptal edilen biletlerin bilet_fiyati toplamı
-- Bilet fiyatı satış anında bilete yazıldığı için (bilet.bilet_fiyati) sefer fiyatı sonradan
-- değişse de ciro değişmez.
--
-- View'lar rapor_role'e açılır; yonetici_role rapor_role üyesidir (V302).
-- ============================================================

-- ------------------------------------------------------------
-- 29. Sefer doluluk oranları
-- ------------------------------------------------------------
-- Koltuk ve satış sayıları ayrı alt sorgularda toplanır; bilet × koltuk
-- birleşiminden doğacak satır çoğalması önlenir.
CREATE VIEW v_rapor_sefer_doluluk AS
SELECT
    s.sefer_id,
    s.guzergah_id,
    g.guzergah_adi,
    s.kalkis_zamani,
    o.plaka,
    s.sefer_durumu,
    ks.toplam_koltuk,
    COALESCE(bs.satilan_koltuk, 0)::int AS satilan_koltuk,
    ROUND(100.0 * COALESCE(bs.satilan_koltuk, 0) / ks.toplam_koltuk, 1) AS doluluk_orani
FROM sefer s
JOIN guzergah g ON g.guzergah_id = s.guzergah_id
JOIN otobus   o ON o.otobus_id   = s.otobus_id
JOIN (
    SELECT otobus_id, COUNT(*)::int AS toplam_koltuk
    FROM koltuk
    GROUP BY otobus_id
) ks ON ks.otobus_id = s.otobus_id
LEFT JOIN (
    SELECT sefer_id, COUNT(*) AS satilan_koltuk
    FROM bilet
    WHERE bilet_durumu = 'AKTIF'
    GROUP BY sefer_id
) bs ON bs.sefer_id = s.sefer_id;

-- ------------------------------------------------------------
-- 30. Aylık ciro (siparişin verildiği aya göre)
-- ------------------------------------------------------------
CREATE VIEW v_rapor_aylik_ciro AS
SELECT
    date_trunc('month', sp.siparis_tarihi)::date                               AS ay,
    COUNT(DISTINCT sp.siparis_id) FILTER (WHERE sp.siparis_durumu = 'AKTIF')::int AS siparis_sayisi,
    COUNT(*) FILTER (WHERE b.bilet_durumu = 'AKTIF')::int                       AS bilet_sayisi,
    COUNT(*) FILTER (WHERE b.bilet_durumu = 'IPTAL')::int                       AS iptal_bilet_sayisi,
    COALESCE(SUM(b.bilet_fiyati) FILTER (WHERE b.bilet_durumu = 'AKTIF'), 0)    AS ciro,
    COALESCE(SUM(b.bilet_fiyati) FILTER (WHERE b.bilet_durumu = 'AKTIF'
                                           AND b.satis_kanali = 'ONLINE'), 0)  AS online_ciro,
    COALESCE(SUM(b.bilet_fiyati) FILTER (WHERE b.bilet_durumu = 'AKTIF'
                                           AND b.satis_kanali = 'GISE'), 0)    AS gise_ciro,
    COALESCE(SUM(b.bilet_fiyati) FILTER (WHERE b.bilet_durumu = 'IPTAL'), 0)    AS iade_tutari
FROM siparis sp
JOIN bilet b ON b.siparis_id = sp.siparis_id
GROUP BY date_trunc('month', sp.siparis_tarihi);

-- ------------------------------------------------------------
-- 31. En popüler güzergahlar
-- ------------------------------------------------------------
-- Popülerlik satılan (aktif) bilet sayısıdır; eşitlikte ciro belirler.
-- ortalama_doluluk iptal edilmemiş seferlerin doluluk ortalamasıdır.
CREATE VIEW v_rapor_populer_guzergah AS
SELECT
    RANK() OVER (ORDER BY COALESCE(SUM(d.satilan_koltuk), 0) DESC,
                          COALESCE(SUM(c.ciro), 0) DESC)::int        AS sira,
    g.guzergah_id,
    g.guzergah_adi,
    ksh.sehir_adi                                                    AS kalkis_sehri,
    vsh.sehir_adi                                                    AS varis_sehri,
    COUNT(d.sefer_id)::int                                           AS sefer_sayisi,
    COALESCE(SUM(d.satilan_koltuk), 0)::int                          AS satilan_bilet,
    COALESCE(SUM(c.ciro), 0)                                         AS ciro,
    ROUND(AVG(d.doluluk_orani), 1)                                   AS ortalama_doluluk
FROM guzergah g
JOIN terminal kt  ON kt.terminal_id = g.kalkis_terminal_id
JOIN sehir    ksh ON ksh.sehir_id   = kt.sehir_id
JOIN terminal vt  ON vt.terminal_id = g.varis_terminal_id
JOIN sehir    vsh ON vsh.sehir_id   = vt.sehir_id
LEFT JOIN v_rapor_sefer_doluluk d
       ON d.guzergah_id = g.guzergah_id AND d.sefer_durumu = 'AKTIF'
LEFT JOIN (
    SELECT sefer_id, SUM(bilet_fiyati) AS ciro
    FROM bilet
    WHERE bilet_durumu = 'AKTIF'
    GROUP BY sefer_id
) c ON c.sefer_id = d.sefer_id
GROUP BY g.guzergah_id, ksh.sehir_id, vsh.sehir_id;

-- ------------------------------------------------------------
-- 32. Şube bazlı satışlar (gişe satışları; hiç satış yapmamış şube de 0 ile listelenir)
-- ------------------------------------------------------------
CREATE VIEW v_rapor_sube_satis AS
SELECT
    sb.sube_id,
    sb.sube_adi,
    t.terminal_adi,
    sh.sehir_adi,
    COUNT(DISTINCT b.siparis_id) FILTER (WHERE b.bilet_durumu = 'AKTIF')::int AS siparis_sayisi,
    COUNT(b.bilet_id) FILTER (WHERE b.bilet_durumu = 'AKTIF')::int            AS bilet_sayisi,
    COUNT(b.bilet_id) FILTER (WHERE b.bilet_durumu = 'IPTAL')::int            AS iptal_bilet_sayisi,
    COALESCE(SUM(b.bilet_fiyati) FILTER (WHERE b.bilet_durumu = 'AKTIF'), 0)  AS ciro,
    MAX(sp.siparis_tarihi)                                                    AS son_satis_tarihi
FROM sube sb
JOIN terminal t  ON t.terminal_id = sb.terminal_id
JOIN sehir    sh ON sh.sehir_id   = t.sehir_id
LEFT JOIN bilet   b  ON b.sube_id     = sb.sube_id
LEFT JOIN siparis sp ON sp.siparis_id = b.siparis_id
GROUP BY sb.sube_id, t.terminal_id, sh.sehir_id;

-- ------------------------------------------------------------
-- 33. Sefer bazlı ortalama puan (yalnızca değerlendirilmiş seferler)
-- ------------------------------------------------------------
CREATE VIEW v_rapor_sefer_puan AS
SELECT
    s.sefer_id,
    g.guzergah_id,
    g.guzergah_adi,
    s.kalkis_zamani,
    o.plaka,
    COUNT(*)::int           AS degerlendirme_sayisi,
    ROUND(AVG(d.puan), 2)   AS ortalama_puan,
    MIN(d.puan)::int        AS en_dusuk_puan,
    MAX(d.puan)::int        AS en_yuksek_puan,
    MAX(d.degerlendirme_tarihi) AS son_degerlendirme_tarihi
FROM degerlendirme d
JOIN sefer    s ON s.sefer_id    = d.sefer_id
JOIN guzergah g ON g.guzergah_id = s.guzergah_id
JOIN otobus   o ON o.otobus_id   = s.otobus_id
GROUP BY s.sefer_id, g.guzergah_id, o.otobus_id;

GRANT SELECT ON
    v_rapor_sefer_doluluk, v_rapor_aylik_ciro, v_rapor_populer_guzergah,
    v_rapor_sube_satis, v_rapor_sefer_puan
TO rapor_role;
