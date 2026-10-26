-- ============================================================
-- V302: Veritabanı rolleri ve GRANT/REVOKE
-- Furkan – Hafta 2
-- ============================================================
-- Bağımlılık: V100, V101, V200, V300
-- Roller grup rolüdür (NOLOGIN). Uygulamanın bağlandığı kullanıcı
-- ilgili role üye yapılarak ya da SET ROLE ile yetkileri daraltılır.
--
--   musteri_role  : sefer arama, kendi kaydı/profili, bilet satın alma,
--                   iptal, değerlendirme
--   gise_role     : sefer arama, gişeden satış ve iptal, şube satışları
--   yonetici_role : tanım tabloları ve personel üzerinde tam yetki,
--                   satış kayıtlarını okuma (rapor_role üyesi)
--   rapor_role    : salt okunur (raporlar)
--
-- Mali kayıtlar (siparis, odeme, bilet) hiçbir role DELETE yetkisiyle
-- açılmaz; iptal durum sütunu güncellenerek yapılır.
-- Roller cluster seviyesinde olduğu için IF NOT EXISTS ile oluşturulur.
-- ============================================================

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'musteri_role') THEN
        CREATE ROLE musteri_role NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'gise_role') THEN
        CREATE ROLE gise_role NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'yonetici_role') THEN
        CREATE ROLE yonetici_role NOLOGIN;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'rapor_role') THEN
        CREATE ROLE rapor_role NOLOGIN;
    END IF;
END
$$;

-- ------------------------------------------------------------
-- REVOKE: varsayılan erişimleri kapat
-- ------------------------------------------------------------
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
REVOKE ALL ON ALL TABLES    IN SCHEMA public FROM PUBLIC;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM PUBLIC;

-- Supabase public şemadaki tabloları default privilege ile anon ve
-- authenticated rollerine açar (PostgREST API'si). Uygulama veritabanına
-- yalnızca Spring Boot üzerinden eriştiği için bu erişim kapatılır.
-- Bu roller yerel PostgreSQL'de yoktur, varsa çalışır.
DO $$
DECLARE
    r TEXT;
BEGIN
    FOREACH r IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
            EXECUTE format('REVOKE ALL ON ALL TABLES    IN SCHEMA public FROM %I', r);
            EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM %I', r);
            EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM %I', r);
        END IF;
    END LOOP;
END
$$;

GRANT USAGE ON SCHEMA public TO musteri_role, gise_role, yonetici_role, rapor_role;

-- ------------------------------------------------------------
-- rapor_role: salt okunur
-- ------------------------------------------------------------
GRANT SELECT ON
    sehir, terminal, sube, otobus, koltuk, guzergah, sefer, sefer_sofor,
    siparis, odeme, bilet, degerlendirme
TO rapor_role;

-- ------------------------------------------------------------
-- Ortak: sefer arama ve koltuk şeması (müşteri ve gişe)
-- ------------------------------------------------------------
GRANT SELECT ON
    sehir, terminal, sube, otobus, koltuk, guzergah, sefer
TO musteri_role, gise_role;

-- ------------------------------------------------------------
-- musteri_role
-- ------------------------------------------------------------
-- Kayıt ve profil (e-posta, kullanıcı tipi değiştirilemez)
GRANT SELECT, INSERT ON kullanici TO musteri_role;
GRANT UPDATE (ad, soyad, telefon, sifre_hash) ON kullanici TO musteri_role;
GRANT SELECT, INSERT ON musteri TO musteri_role;

-- Satın alma (sipariş + bilet + ödeme tek transaction'da)
GRANT SELECT, INSERT ON siparis, bilet, odeme TO musteri_role;

-- İptal: yalnızca durum sütunları
GRANT UPDATE (siparis_durumu) ON siparis TO musteri_role;
GRANT UPDATE (bilet_durumu)   ON bilet   TO musteri_role;
GRANT UPDATE (odeme_durumu)   ON odeme   TO musteri_role;

-- Değerlendirme
GRANT SELECT, INSERT ON degerlendirme TO musteri_role;
GRANT UPDATE (puan, yorum, degerlendirme_tarihi) ON degerlendirme TO musteri_role;

GRANT USAGE ON SEQUENCE
    kullanici_kullanici_id_seq, siparis_siparis_id_seq,
    bilet_bilet_id_seq, odeme_odeme_id_seq
TO musteri_role;

-- ------------------------------------------------------------
-- gise_role
-- ------------------------------------------------------------
-- Görevlinin şubesini bulmak için
GRANT SELECT ON gise_gorevlisi TO gise_role;

-- Üye yolcuya satışta müşteriyi e-postayla bulmak için (şifre hariç)
GRANT SELECT (kullanici_id, ad, soyad, eposta, telefon) ON kullanici TO gise_role;
GRANT SELECT ON musteri TO gise_role;

-- Satış ve iptal
GRANT SELECT, INSERT ON siparis, bilet, odeme TO gise_role;
GRANT UPDATE (siparis_durumu) ON siparis TO gise_role;
GRANT UPDATE (bilet_durumu)   ON bilet   TO gise_role;
GRANT UPDATE (odeme_durumu)   ON odeme   TO gise_role;

GRANT USAGE ON SEQUENCE
    siparis_siparis_id_seq, bilet_bilet_id_seq, odeme_odeme_id_seq
TO gise_role;

-- ------------------------------------------------------------
-- yonetici_role
-- ------------------------------------------------------------
GRANT rapor_role TO yonetici_role;

-- Tanımlar, filo, güzergah, sefer planlama ve şoför atama
GRANT SELECT, INSERT, UPDATE, DELETE ON
    sehir, terminal, sube, otobus, koltuk, guzergah, sefer, sefer_sofor
TO yonetici_role;

-- Personel kaydı (kullanıcı hiyerarşisi)
GRANT SELECT, INSERT, UPDATE, DELETE ON
    kullanici, personel, sofor, muavin, gise_gorevlisi, yonetici
TO yonetici_role;
GRANT SELECT ON musteri TO yonetici_role;

-- Sefer iptali sonrası biletlerin iptali/iadesi
GRANT UPDATE (siparis_durumu) ON siparis TO yonetici_role;
GRANT UPDATE (bilet_durumu)   ON bilet   TO yonetici_role;
GRANT UPDATE (odeme_durumu)   ON odeme   TO yonetici_role;

GRANT USAGE ON SEQUENCE
    kullanici_kullanici_id_seq, sehir_sehir_id_seq, terminal_terminal_id_seq,
    sube_sube_id_seq, otobus_otobus_id_seq, guzergah_guzergah_id_seq,
    sefer_sefer_id_seq
TO yonetici_role;

-- Yönetici değerlendirmeleri yalnızca okur, mali kayıtları silemez
REVOKE INSERT, UPDATE, DELETE ON degerlendirme FROM yonetici_role;
REVOKE DELETE ON siparis, odeme, bilet FROM yonetici_role;
