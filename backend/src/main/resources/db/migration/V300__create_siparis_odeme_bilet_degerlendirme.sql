-- ============================================================
-- V300: Sipariş, Ödeme, Bilet, Değerlendirme
-- Nisanur – Hafta 1
-- ============================================================
-- Bağımlılık: V100 (musteri), V200 (sefer, sube, otobus, koltuk)
-- Derived attribute'lar (toplam_tutar, seyahat_tipi) saklanmaz,
-- sorgu/view ile hesaplanır.
-- Mali kayıtlar (bilet, odeme → siparis) ON DELETE RESTRICT
-- ============================================================

-- Sipariş
-- musteri_id nullable: gişeden üye olmayan yolcuya yapılan satışın
-- müşterisi yoktur (partial participation). Müşteri hesabını silse de
-- satış kaydı korunur → ON DELETE SET NULL
CREATE TABLE siparis (
    siparis_id      SERIAL       PRIMARY KEY,
    musteri_id      INTEGER
                    REFERENCES musteri(kullanici_id) ON DELETE SET NULL,
    siparis_tarihi  TIMESTAMP    NOT NULL DEFAULT now(),
    siparis_durumu  VARCHAR(10)  NOT NULL DEFAULT 'AKTIF'
                    CHECK (siparis_durumu IN ('AKTIF', 'IPTAL'))
);

-- Ödeme (simüle)
-- Sipariş ile 1:1 → siparis_id UNIQUE
-- İade kaydı odeme_durumu = 'IADE_EDILDI' ile tutulur
CREATE TABLE odeme (
    odeme_id        SERIAL        PRIMARY KEY,
    siparis_id      INTEGER       NOT NULL UNIQUE
                    REFERENCES siparis(siparis_id) ON DELETE RESTRICT,
    tutar           NUMERIC(10,2) NOT NULL CHECK (tutar > 0),
    odeme_yontemi   VARCHAR(15)   NOT NULL
                    CHECK (odeme_yontemi IN ('KREDI_KARTI', 'NAKIT')),
    odeme_durumu    VARCHAR(15)   NOT NULL DEFAULT 'BASARILI'
                    CHECK (odeme_durumu IN ('BASARILI', 'IADE_EDILDI'))
);

-- Bilet
-- otobus_id tutulmaz (sefer_id üzerinden bellidir, 3NF).
-- sube_id yalnızca gişe satışında dolu (partial participation).
CREATE TABLE bilet (
    bilet_id        SERIAL        PRIMARY KEY,
    siparis_id      INTEGER       NOT NULL
                    REFERENCES siparis(siparis_id) ON DELETE RESTRICT,
    sefer_id        INTEGER       NOT NULL
                    REFERENCES sefer(sefer_id) ON DELETE RESTRICT,
    koltuk_no       INTEGER       NOT NULL,
    sube_id         INTEGER
                    REFERENCES sube(sube_id) ON DELETE RESTRICT,
    yolcu_ad_soyad  VARCHAR(100)  NOT NULL,
    yolcu_tc        CHAR(11)      NOT NULL
                    CHECK (yolcu_tc ~ '^[0-9]{11}$'),
    cinsiyet        CHAR(1)       NOT NULL
                    CHECK (cinsiyet IN ('E', 'K')),
    bilet_fiyati    NUMERIC(10,2) NOT NULL CHECK (bilet_fiyati > 0),
    satis_kanali    VARCHAR(10)   NOT NULL
                    CHECK (satis_kanali IN ('ONLINE', 'GISE')),
    bilet_durumu    VARCHAR(10)   NOT NULL DEFAULT 'AKTIF'
                    CHECK (bilet_durumu IN ('AKTIF', 'IPTAL')),
    -- Gişe satışında şube zorunlu, online satışta şube olmaz
    CONSTRAINT chk_bilet_kanal_sube CHECK (
        (satis_kanali = 'GISE'   AND sube_id IS NOT NULL) OR
        (satis_kanali = 'ONLINE' AND sube_id IS NULL)
    )
);

-- Aynı koltuk aynı seferde iki kez satılamaz (iptal edilenler hariç)
CREATE UNIQUE INDEX ux_bilet_sefer_koltuk_aktif
    ON bilet (sefer_id, koltuk_no)
    WHERE bilet_durumu <> 'IPTAL';

-- Değerlendirme (Müşteri–Sefer M:N, puan ve yorum öznitelikli)
-- FK'ler composite PK'nin parçası olduğu için SET NULL olamaz → CASCADE
CREATE TABLE degerlendirme (
    musteri_id           INTEGER   NOT NULL
                         REFERENCES musteri(kullanici_id) ON DELETE CASCADE,
    sefer_id             INTEGER   NOT NULL
                         REFERENCES sefer(sefer_id) ON DELETE CASCADE,
    puan                 SMALLINT  NOT NULL CHECK (puan BETWEEN 1 AND 5),
    yorum                VARCHAR(500),
    degerlendirme_tarihi TIMESTAMP NOT NULL DEFAULT now(),
    PRIMARY KEY (musteri_id, sefer_id)
);

-- ============================================================
-- Trigger: bilet.koltuk_no, o seferin otobüsünde gerçekten var mı?
-- ============================================================
CREATE OR REPLACE FUNCTION fn_bilet_koltuk_kontrol()
RETURNS TRIGGER AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM sefer s
        JOIN koltuk k ON k.otobus_id = s.otobus_id
        WHERE s.sefer_id = NEW.sefer_id
          AND k.koltuk_no = NEW.koltuk_no
    ) THEN
        RAISE EXCEPTION 'Koltuk % sefer % otobüsünde bulunmuyor',
            NEW.koltuk_no, NEW.sefer_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_bilet_koltuk_kontrol
    BEFORE INSERT OR UPDATE OF sefer_id, koltuk_no ON bilet
    FOR EACH ROW
    EXECUTE FUNCTION fn_bilet_koltuk_kontrol();
