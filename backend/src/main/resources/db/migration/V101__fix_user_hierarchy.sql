-- ============================================================
-- V101: Kullanıcı hiyerarşisi düzeltmeleri (ara rapora uyum)
-- Hafta 1 (bu hafta Nisanur yazdı)
-- ============================================================
-- 1. kullanici.kullanici_tipi eklendi
-- 2. personel.personel_tipi eklendi
-- 3. src_belge_no muavin'den sofor'a taşındı
-- 4. gise_gorevlisi.sube_id NOT NULL yapıldı
-- Not: Uygulandığı sırada tablolar boştu; NOT NULL sütunlar doğrudan eklenir.
-- ============================================================

-- 1. Kullanıcı tipi (Müşteri | Personel)
ALTER TABLE kullanici
    ADD COLUMN kullanici_tipi VARCHAR(10) NOT NULL
    CHECK (kullanici_tipi IN ('MUSTERI', 'PERSONEL'));

-- 2. Personel tipi (Şoför | Muavin | Gişe Görevlisi | Yönetici)
ALTER TABLE personel
    ADD COLUMN personel_tipi VARCHAR(15) NOT NULL
    CHECK (personel_tipi IN ('SOFOR', 'MUAVIN', 'GISE_GOREVLISI', 'YONETICI'));

-- 3. src_belge_no şoföre ait (SRC belgesi), muavinde olmamalı
ALTER TABLE muavin DROP COLUMN src_belge_no;

ALTER TABLE sofor
    ADD COLUMN src_belge_no VARCHAR(20) NOT NULL;

-- 4. Her gişe görevlisi bir şubede çalışır
--    (sube FK'si V200'de, sube tablosuyla birlikte eklenir)
ALTER TABLE gise_gorevlisi ALTER COLUMN sube_id SET NOT NULL;
