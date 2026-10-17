-- ============================================================
-- V200: Şehir, Terminal, Şube, Otobüs, Koltuk, Güzergah, Sefer
-- Nadide – Hafta 1 (bu hafta Nisanur yazdı)
-- ============================================================
-- Bağımlılık: V100 (muavin, sofor, gise_gorevlisi)
-- Weak entity: Koltuk → Otobüs (identifying: içerir, partial key: koltuk_no)
-- Derived attribute: doluluk_orani saklanmaz, sorgu/view ile hesaplanır.
-- ============================================================

-- Şehir
CREATE TABLE sehir (
    sehir_id        SERIAL       PRIMARY KEY,
    sehir_adi       VARCHAR(50)  NOT NULL UNIQUE
);

-- Terminal (bir şehirde bulunur)
CREATE TABLE terminal (
    terminal_id     SERIAL       PRIMARY KEY,
    sehir_id        INTEGER      NOT NULL
                    REFERENCES sehir(sehir_id) ON DELETE RESTRICT,
    terminal_adi    VARCHAR(100) NOT NULL,
    UNIQUE (sehir_id, terminal_adi)
);

-- Şube (bir terminalde yer alır)
CREATE TABLE sube (
    sube_id         SERIAL       PRIMARY KEY,
    terminal_id     INTEGER      NOT NULL
                    REFERENCES terminal(terminal_id) ON DELETE RESTRICT,
    sube_adi        VARCHAR(100) NOT NULL,
    telefon         VARCHAR(15)
);

-- V100'de bekleyen FK: gise_gorevlisi.sube_id → sube
ALTER TABLE gise_gorevlisi
    ADD CONSTRAINT fk_gise_gorevlisi_sube
    FOREIGN KEY (sube_id) REFERENCES sube(sube_id) ON DELETE RESTRICT;

-- Otobüs
CREATE TABLE otobus (
    otobus_id       SERIAL       PRIMARY KEY,
    plaka           VARCHAR(15)  NOT NULL UNIQUE,
    model           VARCHAR(50)  NOT NULL,
    koltuk_duzeni   VARCHAR(5)   NOT NULL
                    CHECK (koltuk_duzeni IN ('2+1', '2+2'))
);

-- Koltuk (weak entity): otobüs olmadan var olamaz → ON DELETE CASCADE
CREATE TABLE koltuk (
    otobus_id       INTEGER      NOT NULL
                    REFERENCES otobus(otobus_id) ON DELETE CASCADE,
    koltuk_no       INTEGER      NOT NULL CHECK (koltuk_no > 0),
    koltuk_tipi     VARCHAR(10)  NOT NULL
                    CHECK (koltuk_tipi IN ('TEKLI', 'CIFTLI')),
    PRIMARY KEY (otobus_id, koltuk_no)
);

-- Güzergah: Terminal'e iki rolle bağlanır (kalkar / varır)
-- tahmini_sure dakika cinsindendir
CREATE TABLE guzergah (
    guzergah_id        SERIAL       PRIMARY KEY,
    guzergah_adi       VARCHAR(100) NOT NULL,
    kalkis_terminal_id INTEGER      NOT NULL
                       REFERENCES terminal(terminal_id) ON DELETE RESTRICT,
    varis_terminal_id  INTEGER      NOT NULL
                       REFERENCES terminal(terminal_id) ON DELETE RESTRICT,
    tahmini_sure       INTEGER      NOT NULL CHECK (tahmini_sure > 0),
    mesafe_km          INTEGER      NOT NULL CHECK (mesafe_km > 0),
    CONSTRAINT chk_guzergah_terminal CHECK (kalkis_terminal_id <> varis_terminal_id)
);

-- Sefer
-- Planlanmış otobüs/güzergah silinemez → RESTRICT
-- Her seferin tam olarak bir muavini olmalı → muavin_id NOT NULL, RESTRICT
CREATE TABLE sefer (
    sefer_id        SERIAL        PRIMARY KEY,
    guzergah_id     INTEGER       NOT NULL
                    REFERENCES guzergah(guzergah_id) ON DELETE RESTRICT,
    otobus_id       INTEGER       NOT NULL
                    REFERENCES otobus(otobus_id) ON DELETE RESTRICT,
    muavin_id       INTEGER       NOT NULL
                    REFERENCES muavin(kullanici_id) ON DELETE RESTRICT,
    kalkis_zamani   TIMESTAMP     NOT NULL,
    taban_fiyat     NUMERIC(10,2) NOT NULL CHECK (taban_fiyat > 0),
    sefer_durumu    VARCHAR(10)   NOT NULL DEFAULT 'AKTIF'
                    CHECK (sefer_durumu IN ('AKTIF', 'IPTAL'))
);

-- Sefer–Şoför (sürer, M:N, surus_sirasi öznitelikli)
-- Bir sefere en fazla 2 şoför: surus_sirasi IN (1,2) + UNIQUE (sefer_id, surus_sirasi)
-- Silinen seferin atamaları da gider → CASCADE
CREATE TABLE sefer_sofor (
    sefer_id        INTEGER      NOT NULL
                    REFERENCES sefer(sefer_id) ON DELETE CASCADE,
    sofor_id        INTEGER      NOT NULL
                    REFERENCES sofor(kullanici_id) ON DELETE RESTRICT,
    surus_sirasi    SMALLINT     NOT NULL CHECK (surus_sirasi IN (1, 2)),
    PRIMARY KEY (sefer_id, sofor_id),
    UNIQUE (sefer_id, surus_sirasi)
);
