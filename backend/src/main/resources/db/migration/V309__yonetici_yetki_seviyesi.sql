-- Yönetici yetki seviyesi iki değer alır:
--   1 = şube yöneticisi, 2 = genel yönetici (şube yöneticilerinin bağlı olduğu en üst kişi).
-- Yönetici, yalnızca kendisinden düşük seviyedeki yöneticiler üzerinde işlem yapabilir (PersonelService).
-- Not: numara 309 çünkü veritabanında V308 uygulanmış durumda; daha küçük numara Flyway'de sıra dışı kalır.

-- Aralık dışında kalmış kayıt varsa kısıttan önce sınırlara çekilir
UPDATE yonetici SET yetki_seviyesi = LEAST(GREATEST(yetki_seviyesi, 1), 2)
WHERE yetki_seviyesi NOT IN (1, 2);

ALTER TABLE yonetici
    ADD CONSTRAINT chk_yonetici_yetki_seviyesi CHECK (yetki_seviyesi IN (1, 2));
