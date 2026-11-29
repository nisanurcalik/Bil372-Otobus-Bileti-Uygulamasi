-- ============================================================
-- V306: Bilet iptali (iade kaydı) ve sefer değerlendirme kuralları
-- Furkan – Hafta 4
-- ============================================================
-- Bağımlılık: V300, V302, V303
--
-- 1. İade kaydı: sipariş iptal edildiğinde ne zaman iptal edildiği, ödeme
--    iade edildiğinde ne zaman iade edildiği tutulur. Zamanları uygulama
--    değil trigger yazar; böylece hangi yoldan iptal edilirse edilsin
--    (müşteri, gişe, yöneticinin sefer iptali) kayıt eksik kalmaz.
--      siparis.iptal_tarihi : siparis_durumu = 'IPTAL' ise dolu, değilse NULL
--      odeme.iade_tarihi    : odeme_durumu   = 'IADE_EDILDI' ise dolu, değilse NULL
--    Tutarlılık CHECK ile de garanti altına alınır.
--
-- 2. Değerlendirme: müşteri yalnızca seyahat ettiği sefere puan verebilir.
--    "Seyahat etti" = müşterinin kendi siparişinde o sefere ait iptal edilmemiş
--    bir bilet var, sefer iptal edilmemiş ve kalkış zamanı geçmiş.
--    Kural uygulamada da kontrol edilir (anlaşılır hata mesajı için); trigger
--    veritabanına başka yoldan yazılsa bile kuralı korur.
--
-- Zaman: kalkis_zamani saat dilimsiz Türkiye saatidir; Supabase sunucusu UTC
-- çalıştığı için şimdiki zaman Europe/Istanbul'a çevrilerek karşılaştırılır.
-- ============================================================

-- ------------------------------------------------------------
-- 1. İptal / iade zamanları
-- ------------------------------------------------------------
ALTER TABLE siparis ADD COLUMN iptal_tarihi TIMESTAMP;
ALTER TABLE odeme   ADD COLUMN iade_tarihi  TIMESTAMP;

-- Seed'deki (V303) önceden iptal edilmiş siparişler: kesin zaman bilinmediği için
-- sipariş tarihi yazılır
UPDATE siparis SET iptal_tarihi = siparis_tarihi WHERE siparis_durumu = 'IPTAL';
UPDATE odeme o
SET iade_tarihi = sp.siparis_tarihi
FROM siparis sp
WHERE sp.siparis_id = o.siparis_id AND o.odeme_durumu = 'IADE_EDILDI';

ALTER TABLE siparis ADD CONSTRAINT chk_siparis_iptal_tarihi CHECK (
    (siparis_durumu = 'IPTAL') = (iptal_tarihi IS NOT NULL)
);
ALTER TABLE odeme ADD CONSTRAINT chk_odeme_iade_tarihi CHECK (
    (odeme_durumu = 'IADE_EDILDI') = (iade_tarihi IS NOT NULL)
);

CREATE OR REPLACE FUNCTION fn_siparis_iptal_tarihi()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.siparis_durumu = 'IPTAL' AND OLD.siparis_durumu IS DISTINCT FROM 'IPTAL' THEN
        NEW.iptal_tarihi := now() AT TIME ZONE 'Europe/Istanbul';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_siparis_iptal_tarihi
    BEFORE UPDATE OF siparis_durumu ON siparis
    FOR EACH ROW
    EXECUTE FUNCTION fn_siparis_iptal_tarihi();

CREATE OR REPLACE FUNCTION fn_odeme_iade_tarihi()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.odeme_durumu = 'IADE_EDILDI' AND OLD.odeme_durumu IS DISTINCT FROM 'IADE_EDILDI' THEN
        NEW.iade_tarihi := now() AT TIME ZONE 'Europe/Istanbul';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_odeme_iade_tarihi
    BEFORE UPDATE OF odeme_durumu ON odeme
    FOR EACH ROW
    EXECUTE FUNCTION fn_odeme_iade_tarihi();

-- ------------------------------------------------------------
-- 2. Değerlendirme kuralı
-- ------------------------------------------------------------
CREATE OR REPLACE FUNCTION fn_degerlendirme_kontrol()
RETURNS TRIGGER AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM bilet b
        JOIN siparis sp ON sp.siparis_id = b.siparis_id
        JOIN sefer s    ON s.sefer_id    = b.sefer_id
        WHERE sp.musteri_id  = NEW.musteri_id
          AND b.sefer_id     = NEW.sefer_id
          AND b.bilet_durumu = 'AKTIF'
          AND s.sefer_durumu = 'AKTIF'
          AND s.kalkis_zamani <= now() AT TIME ZONE 'Europe/Istanbul'
    ) THEN
        RAISE EXCEPTION 'Müşteri % sefer % ile seyahat etmemiş; değerlendirme yapamaz',
            NEW.musteri_id, NEW.sefer_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_degerlendirme_kontrol
    BEFORE INSERT OR UPDATE OF musteri_id, sefer_id ON degerlendirme
    FOR EACH ROW
    EXECUTE FUNCTION fn_degerlendirme_kontrol();

-- ------------------------------------------------------------
-- View: bilet detayına iptal / iade zamanları eklenir
-- ------------------------------------------------------------
-- CREATE OR REPLACE VIEW yeni sütunları yalnızca sona eklemeye izin verir;
-- V304'teki sütunlar aynı sırayla korunur.
CREATE OR REPLACE VIEW v_bilet_detay AS
SELECT
    b.bilet_id,
    b.siparis_id,
    sp.musteri_id,
    sp.siparis_tarihi,
    sp.siparis_durumu,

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

    o.plaka,
    o.model          AS otobus_modeli,
    o.koltuk_duzeni,
    b.koltuk_no,
    k.koltuk_tipi,

    b.yolcu_ad_soyad,
    b.yolcu_tc,
    b.cinsiyet,

    b.bilet_fiyati,
    b.bilet_durumu,
    b.satis_kanali,
    b.sube_id,
    sb.sube_adi,

    od.tutar         AS odeme_tutari,
    od.odeme_yontemi,
    od.odeme_durumu,

    CASE WHEN COUNT(DISTINCT b2.sefer_id) > 1 THEN 'GIDIS_DONUS' ELSE 'TEK_YON' END
                     AS seyahat_tipi,
    CASE
        WHEN COUNT(DISTINCT b2.sefer_id) = 1 THEN 'TEK_YON'
        WHEN s.kalkis_zamani = MIN(s2.kalkis_zamani) THEN 'GIDIS'
        ELSE 'DONUS'
    END              AS yon,
    COUNT(b2.bilet_id)::int AS siparis_bilet_sayisi,

    -- V306
    sp.iptal_tarihi,
    od.iade_tarihi,
    MIN(s2.kalkis_zamani) AS siparis_ilk_kalkis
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
JOIN bilet    b2  ON b2.siparis_id  = b.siparis_id
JOIN sefer    s2  ON s2.sefer_id    = b2.sefer_id
GROUP BY
    b.bilet_id, sp.siparis_id, s.sefer_id, g.guzergah_id,
    ksh.sehir_id, kt.terminal_id, vsh.sehir_id, vt.terminal_id,
    o.otobus_id, k.otobus_id, k.koltuk_no, sb.sube_id, od.odeme_id;
