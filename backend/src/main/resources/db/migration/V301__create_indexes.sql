-- ============================================================
-- V301: Index'ler
-- Furkan – Hafta 2
-- ============================================================
-- Bağımlılık: V200, V300
-- PostgreSQL PK ve UNIQUE kısıtları için index'i kendisi oluşturur,
-- FK sütunları için oluşturmaz. Aşağıdakiler sık kullanılan sorgular
-- (arama, biletlerim, iptal, gişe satış listesi, raporlar) içindir.
-- ============================================================

-- Sefer arama: güzergah + kalkış zamanı aralığı
-- (WHERE guzergah_id = ? AND kalkis_zamani >= ? AND kalkis_zamani < ?)
CREATE INDEX ix_sefer_guzergah_kalkis
    ON sefer (guzergah_id, kalkis_zamani);

-- Arama şehirden başlar: şehir → terminal → güzergah
CREATE INDEX ix_terminal_sehir
    ON terminal (sehir_id);

CREATE INDEX ix_guzergah_kalkis_varis
    ON guzergah (kalkis_terminal_id, varis_terminal_id);

-- Seferin biletleri (boş koltuk sayısı, koltuk şeması, doluluk raporu).
-- ux_bilet_sefer_koltuk_aktif yalnızca iptal edilmemiş biletleri kapsar,
-- iptal edilenler dahil tüm biletler için ayrı index gerekir.
CREATE INDEX ix_bilet_sefer
    ON bilet (sefer_id);

-- Siparişin biletleri (bilet detayı, gidiş-dönüş komple iptali)
CREATE INDEX ix_bilet_siparis
    ON bilet (siparis_id);

-- Şubenin satışları (gişe günlük satış listesi, şube bazlı satış raporu).
-- Online biletlerde sube_id NULL olduğu için partial index yeterli.
CREATE INDEX ix_bilet_sube
    ON bilet (sube_id)
    WHERE sube_id IS NOT NULL;

-- Biletlerim: müşterinin siparişleri
CREATE INDEX ix_siparis_musteri
    ON siparis (musteri_id);

-- Günlük satış listesi ve aylık ciro raporu tarih aralığıyla filtreler
CREATE INDEX ix_siparis_tarih
    ON siparis (siparis_tarihi);

-- Sefer bazlı ortalama puan: PK (musteri_id, sefer_id) sefer_id ile
-- başlayan sorgularda kullanılamaz
CREATE INDEX ix_degerlendirme_sefer
    ON degerlendirme (sefer_id);

-- Şoförün seferleri: PK (sefer_id, sofor_id) sofor_id ile başlayan
-- sorgularda kullanılamaz
CREATE INDEX ix_sefer_sofor_sofor
    ON sefer_sofor (sofor_id);

-- Otobüsün ve muavinin seferleri (atama sırasında çakışma kontrolü,
-- RESTRICT kontrolünde tam tarama yapılmaması)
CREATE INDEX ix_sefer_otobus
    ON sefer (otobus_id, kalkis_zamani);

CREATE INDEX ix_sefer_muavin
    ON sefer (muavin_id);
