-- ============================================================
-- V100: Kullanıcı Specialization Hierarchy
-- Nisanur – Hafta 1
-- ============================================================
-- Disjoint specialization: Kullanıcı → Müşteri | Personel
--                          Personel  → Şoför | Muavin | Gişe Görevlisi | Yönetici
-- Silme kuralı: alt sınıf → üst sınıf ON DELETE CASCADE
-- ============================================================

-- Üst sınıf
CREATE TABLE kullanici (
    kullanici_id    SERIAL       PRIMARY KEY,
    ad              VARCHAR(50)  NOT NULL,
    soyad           VARCHAR(50)  NOT NULL,
    eposta          VARCHAR(100) NOT NULL UNIQUE,
    sifre_hash      VARCHAR(255) NOT NULL,
    telefon         VARCHAR(15)
);

-- Alt sınıf: Müşteri
CREATE TABLE musteri (
    kullanici_id    INTEGER      PRIMARY KEY
                    REFERENCES kullanici(kullanici_id) ON DELETE CASCADE
);

-- Alt sınıf: Personel
CREATE TABLE personel (
    kullanici_id    INTEGER      PRIMARY KEY
                    REFERENCES kullanici(kullanici_id) ON DELETE CASCADE,
    sicil_no        VARCHAR(20)  NOT NULL UNIQUE,
    ise_giris_tarihi DATE        NOT NULL
);

-- Alt sınıf: Şoför (Personel altında)
CREATE TABLE sofor (
    kullanici_id    INTEGER      PRIMARY KEY
                    REFERENCES personel(kullanici_id) ON DELETE CASCADE,
    ehliyet_sinifi  VARCHAR(5)   NOT NULL
);

-- Alt sınıf: Muavin (Personel altında)
CREATE TABLE muavin (
    kullanici_id    INTEGER      PRIMARY KEY
                    REFERENCES personel(kullanici_id) ON DELETE CASCADE,
    src_belge_no    VARCHAR(20)  NOT NULL
);

-- Alt sınıf: Gişe Görevlisi (Personel altında)
-- NOT: sube_id sütunu eklendi ancak FK kısıtı yok.
--      sube tablosu Nadide tarafından V2'de oluşturulacak,
--      FK kısıtı o migration'da eklenecek.
CREATE TABLE gise_gorevlisi (
    kullanici_id    INTEGER      PRIMARY KEY
                    REFERENCES personel(kullanici_id) ON DELETE CASCADE,
    sube_id         INTEGER
);

-- Alt sınıf: Yönetici (Personel altında)
CREATE TABLE yonetici (
    kullanici_id    INTEGER      PRIMARY KEY
                    REFERENCES personel(kullanici_id) ON DELETE CASCADE,
    yetki_seviyesi  INTEGER      NOT NULL DEFAULT 1
);
