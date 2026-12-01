-- Üyenin kendi T.C. Kimlik No'su ve cinsiyeti hesapta saklanır.
-- Önceden gişe, üyeyi geçmiş biletlerindeki yolcu TC'sinden buluyordu:
--   * hiç bilet almamış üye bulunamıyordu,
--   * üyenin başkası (ör. annesi) için aldığı biletteki TC de üyenin hesabını getiriyordu.
-- Artık gişe üyeyi kullanici.tc_kimlik_no ile bulur. Bir TC yalnızca bir hesaba bağlanabilir.
-- Personel de bu tabloda olduğu için sütunlar boş bırakılabilir; müşteri kaydında zorunluluk uygulamada (AuthService) sağlanır.

ALTER TABLE kullanici
    ADD COLUMN tc_kimlik_no CHAR(11),
    ADD COLUMN cinsiyet     CHAR(1);

-- Mevcut üyeler: kendi adı-soyadıyla eşleşen en son yolcu kaydındaki TC ve cinsiyet hesaba yazılır.
-- Başkası adına alınmış biletler (ad-soyad tutmaz) dikkate alınmaz.
-- Aynı TC birden fazla üyeye eşleşirse hiçbirine yazılmaz (benzersizlik kısıtı bozulmasın); bu üyeler TC'yi profilden ekler.
WITH aday AS (
    SELECT DISTINCT ON (s.musteri_id)
           s.musteri_id, b.yolcu_tc, b.cinsiyet
    FROM bilet b
    JOIN siparis   s ON s.siparis_id   = b.siparis_id
    JOIN kullanici k ON k.kullanici_id = s.musteri_id
    WHERE s.musteri_id IS NOT NULL
      AND b.yolcu_tc ~ '^[0-9]{11}$'
      AND lower(trim(b.yolcu_ad_soyad)) = lower(trim(k.ad) || ' ' || trim(k.soyad))
    ORDER BY s.musteri_id, b.bilet_id DESC
),
tekil AS (
    SELECT * FROM aday
    WHERE yolcu_tc IN (SELECT yolcu_tc FROM aday GROUP BY yolcu_tc HAVING COUNT(*) = 1)
)
UPDATE kullanici k
SET tc_kimlik_no = t.yolcu_tc,
    cinsiyet     = CASE WHEN t.cinsiyet IN ('E', 'K') THEN t.cinsiyet END
FROM tekil t
WHERE k.kullanici_id = t.musteri_id;

ALTER TABLE kullanici
    ADD CONSTRAINT ux_kullanici_tc_kimlik_no UNIQUE (tc_kimlik_no),
    ADD CONSTRAINT chk_kullanici_tc_kimlik_no CHECK (tc_kimlik_no ~ '^[0-9]{11}$'),
    ADD CONSTRAINT chk_kullanici_cinsiyet     CHECK (cinsiyet IN ('E', 'K'));

-- Sütun bazlı yetkiler (V302 ile uyumlu):
-- müşteri TC'sini (boşsa bir kez) ve cinsiyetini profilden günceller; gişe üyeyi TC ile arar.
GRANT UPDATE (tc_kimlik_no, cinsiyet) ON kullanici TO musteri_role;
GRANT SELECT (tc_kimlik_no, cinsiyet) ON kullanici TO gise_role;
