-- ============================================================
-- V305: Supabase varsayılan yetkilerini kapatma
-- Furkan – Hafta 3
-- ============================================================
-- V302 anon ve authenticated rollerinin yetkilerini yalnızca o anda var olan
-- tablolardan almıştı. Supabase ise public şemada SONRADAN oluşturulan her
-- tablo/view/sequence/fonksiyonu "default privileges" ile bu rollere yeniden açar.
-- Sonuç: V304'teki v_bilet_detay (yolcu adı, TC no) Supabase REST API'sinden
-- anon key ile okunabilir hale gelmişti.
--
-- 1. Şu ana kadar oluşturulmuş her şeyden yetkiler tekrar alınır.
-- 2. Migration'ları çalıştıran rolün (postgres) default privileges ayarından
--    anon/authenticated çıkarılır; bundan sonra eklenen nesneler otomatik açılmaz.
-- Bu roller yerel PostgreSQL'de yoktur; yoksa hiçbir şey yapılmaz.
-- ============================================================

DO $$
DECLARE
    r TEXT;
BEGIN
    FOREACH r IN ARRAY ARRAY['anon', 'authenticated'] LOOP
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
            EXECUTE format('REVOKE ALL ON ALL TABLES    IN SCHEMA public FROM %I', r);
            EXECUTE format('REVOKE ALL ON ALL SEQUENCES IN SCHEMA public FROM %I', r);
            EXECUTE format('REVOKE ALL ON ALL FUNCTIONS IN SCHEMA public FROM %I', r);

            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON TABLES    FROM %I', r);
            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON SEQUENCES FROM %I', r);
            EXECUTE format('ALTER DEFAULT PRIVILEGES IN SCHEMA public REVOKE ALL ON FUNCTIONS FROM %I', r);
        END IF;
    END LOOP;
END
$$;
