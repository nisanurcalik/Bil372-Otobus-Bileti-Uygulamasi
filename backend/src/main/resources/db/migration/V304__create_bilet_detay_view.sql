-- ============================================================
-- V304: Bilet detay view'ı
-- Furkan – Hafta 3
-- ============================================================
-- Bağımlılık: V200, V300
-- Biletlerim listesi, bilet detayı ve bilet PDF'i aynı satırı kullanır.
-- İleride gişe iptali ve günlük satış listesi de bu view'dan okuyabilir.
--
-- Derived attribute'lar burada hesaplanır (tabloda saklanmaz):
--   tahmini_varis_zamani = kalkis_zamani + guzergah.tahmini_sure (dakika)
--   seyahat_tipi         = siparişte birden fazla sefer varsa GIDIS_DONUS, yoksa TEK_YON
--   yon                  = gidiş-dönüş siparişinde kalkışı en erken olan sefer GIDIS,
--                          diğeri DONUS; tek yön siparişte TEK_YON
--   siparis_bilet_sayisi = siparişteki bilet sayısı
--
-- "Geçmiş / gelecek" ayrımı view'da yapılmaz: now()'a bağlı olduğu için
-- sorguda hesaplanır (BiletService).
-- ============================================================

CREATE VIEW v_bilet_detay AS
SELECT
    b.bilet_id,
    b.siparis_id,
    sp.musteri_id,
    sp.siparis_tarihi,
    sp.siparis_durumu,

    -- Sefer ve güzergah
    s.sefer_id,
    s.kalkis_zamani,
    s.kalkis_zamani + make_interval(mins => g.tahmini_sure) AS tahmini_varis_zamani,
    s.sefer_durumu,
    g.guzergah_adi,
    g.tahmini_sure,
    g.mesafe_km,
    ksh.sehir_adi    AS kalkis_sehri,
    kt.terminal_adi  AS kalkis_terminali,
    vsh.sehir_adi    AS varis_sehri,
    vt.terminal_adi  AS varis_terminali,

    -- Otobüs ve koltuk
    o.plaka,
    o.model          AS otobus_modeli,
    o.koltuk_duzeni,
    b.koltuk_no,
    k.koltuk_tipi,

    -- Yolcu
    b.yolcu_ad_soyad,
    b.yolcu_tc,
    b.cinsiyet,

    -- Bilet ve satış
    b.bilet_fiyati,
    b.bilet_durumu,
    b.satis_kanali,
    b.sube_id,
    sb.sube_adi,

    -- Ödeme (sipariş ile 1:1)
    od.tutar         AS odeme_tutari,
    od.odeme_yontemi,
    od.odeme_durumu,

    -- Derived
    CASE WHEN COUNT(DISTINCT b2.sefer_id) > 1 THEN 'GIDIS_DONUS' ELSE 'TEK_YON' END
                     AS seyahat_tipi,
    CASE
        WHEN COUNT(DISTINCT b2.sefer_id) = 1 THEN 'TEK_YON'
        WHEN s.kalkis_zamani = MIN(s2.kalkis_zamani) THEN 'GIDIS'
        ELSE 'DONUS'
    END              AS yon,
    COUNT(b2.bilet_id)::int AS siparis_bilet_sayisi
FROM bilet b
JOIN siparis  sp  ON sp.siparis_id  = b.siparis_id
JOIN sefer    s   ON s.sefer_id     = b.sefer_id
JOIN guzergah g   ON g.guzergah_id  = s.guzergah_id
JOIN terminal kt  ON kt.terminal_id = g.kalkis_terminal_id
JOIN sehir    ksh ON ksh.sehir_id   = kt.sehir_id
JOIN terminal vt  ON vt.terminal_id = g.varis_terminal_id
JOIN sehir    vsh ON vsh.sehir_id   = vt.sehir_id
JOIN otobus   o   ON o.otobus_id    = s.otobus_id
JOIN koltuk   k   ON k.otobus_id    = s.otobus_id AND k.koltuk_no = b.koltuk_no
LEFT JOIN sube  sb ON sb.sube_id    = b.sube_id
LEFT JOIN odeme od ON od.siparis_id = b.siparis_id
-- Aynı siparişin bütün biletleri (seyahat tipi ve yön için)
JOIN bilet    b2  ON b2.siparis_id  = b.siparis_id
JOIN sefer    s2  ON s2.sefer_id    = b2.sefer_id
GROUP BY
    b.bilet_id, sp.siparis_id, s.sefer_id, g.guzergah_id,
    ksh.sehir_id, kt.terminal_id, vsh.sehir_id, vt.terminal_id,
    o.otobus_id, k.otobus_id, k.koltuk_no, sb.sube_id, od.odeme_id;

-- View owner'ın yetkisiyle çalışır; rollere ayrıca SELECT verilir (V302 ile aynı yetki modeli).
-- Müşteri yalnızca kendi biletlerini görür: filtre (musteri_id = oturumdaki kullanıcı)
-- uygulama katmanında uygulanır.
GRANT SELECT ON v_bilet_detay TO musteri_role, gise_role, rapor_role;
