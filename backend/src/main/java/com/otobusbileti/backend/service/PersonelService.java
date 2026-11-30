package com.otobusbileti.backend.service;

/*Yönetici modülü: personel kaydı (specialization hierarchy).

  kullanici (kullanici_tipi = PERSONEL)
    └─ personel (personel_tipi)
         └─ sofor | muavin | gise_gorevlisi | yonetici   (disjoint, tam olarak biri)

Ekleme üç tabloya tek transaction'da yazar; herhangi bir adım başarısız olursa hepsi geri alınır.
Silme yalnızca kullanici satırını siler, alt tablolar ON DELETE CASCADE ile gider. Seferde görevli
şoför/muavin RESTRICT nedeniyle silinemez (sefer.muavin_id, sefer_sofor.sofor_id); bu durumda
veritabanının hatası anlaşılır bir mesaja çevrilir.

Sicil no: "P" + 4 haneli kullanici_id (seed data'daki P0001…P0046 biçimi). kullanici_id tekil
olduğu için sicil no da tekildir; 9999'dan büyük id'lerde hane sayısı artar, kesilmez.

Şifre: sofor/muavin sisteme giriş yapamaz (AuthService rol üretmez) ama sifre_hash NOT NULL olduğu
için rastgele bir değerin hash'i yazılır; bu değer hiçbir yerde saklanmaz, yani kullanılamaz.

Yetki seviyesi: 1 = şube yöneticisi, 2 = genel yönetici. Yönetici hesabı üzerindeki her işlem (ekleme,
güncelleme, şifre sıfırlama, silme) yalnızca hedef seviye işlemi yapanınkinden düşükse yapılır: genel yönetici
şube yöneticilerini yönetir, şube yöneticisi hiçbir yönetici hesabına dokunamaz, kimse kendisine eşit ya da
yüksek seviyede hesap oluşturamaz. Seviye token'dan değil her istekte veritabanından okunur.*/

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.PersonelGuncellemeIstegi;
import com.otobusbileti.backend.dto.PersonelIstegi;
import com.otobusbileti.backend.dto.PersonelResponse;

@Service
public class PersonelService {

    private static final List<String> TIPLER = List.of("SOFOR", "MUAVIN", "GISE_GOREVLISI", "YONETICI");

    private static final String PERSONEL_SORGUSU = """
            SELECT k.kullanici_id, k.ad, k.soyad, k.eposta, k.telefon,
                   p.sicil_no, p.ise_giris_tarihi, p.personel_tipi,
                   so.ehliyet_sinifi, so.src_belge_no,
                   g.sube_id, sb.sube_adi,
                   y.yetki_seviyesi
            FROM personel p
            JOIN kullanici k            ON k.kullanici_id  = p.kullanici_id
            LEFT JOIN sofor so          ON so.kullanici_id = p.kullanici_id
            LEFT JOIN gise_gorevlisi g  ON g.kullanici_id  = p.kullanici_id
            LEFT JOIN sube sb           ON sb.sube_id      = g.sube_id
            LEFT JOIN yonetici y        ON y.kullanici_id  = p.kullanici_id
            """;

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public PersonelService(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    // ------------------------------------------------------------ Listeleme

    public List<PersonelResponse> personeller(String tip) {
        List<Object> parametreler = new ArrayList<>();
        String sql = PERSONEL_SORGUSU;
        if (tip != null && !tip.isBlank()) {
            if (!TIPLER.contains(tip)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz personel tipi");
            }
            sql += " WHERE p.personel_tipi = ?";
            parametreler.add(tip);
        }
        sql += " ORDER BY p.personel_tipi, k.ad, k.soyad";
        return jdbcTemplate.query(sql, this::personelOku, parametreler.toArray());
    }

    // ---------------------------------------------------------------- Ekleme

    @Transactional
    public PersonelResponse personelEkle(PersonelIstegi istek, Integer islemiYapanId) {
        String tip = istek.personelTipi();
        tipeOzelAlanlariDogrula(tip, istek.ehliyetSinifi(), istek.srcBelgeNo(), istek.subeId(), istek.yetkiSeviyesi());
        if (tip.equals("YONETICI")) {
            seviyeKontrolu(islemiYapanId, istek.yetkiSeviyesi());
        }

        boolean girisYapabilir = tip.equals("GISE_GOREVLISI") || tip.equals("YONETICI");
        String sifre;
        if (girisYapabilir) {
            if (istek.sifre() == null || istek.sifre().length() < 8) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Gişe görevlisi ve yönetici için en az 8 karakterlik bir şifre girilmeli");
            }
            sifre = istek.sifre();
        } else {
            sifre = UUID.randomUUID().toString();
        }

        // 1) Üst sınıf: kullanici
        Integer id;
        try {
            id = jdbcTemplate.queryForObject("""
                    INSERT INTO kullanici (ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi)
                    VALUES (?, ?, ?, ?, ?, 'PERSONEL')
                    RETURNING kullanici_id
                    """, Integer.class,
                    istek.ad().trim(), istek.soyad().trim(),
                    istek.eposta().trim().toLowerCase(Locale.ROOT),
                    passwordEncoder.encode(sifre), bosIseNull(istek.telefon()));
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bu e-posta adresiyle kayıtlı bir hesap var");
        }

        // 2) Ara sınıf: personel
        jdbcTemplate.update("""
                INSERT INTO personel (kullanici_id, sicil_no, ise_giris_tarihi, personel_tipi)
                VALUES (?, ?, ?, ?)
                """, id, String.format("P%04d", id), istek.iseGirisTarihi(), tip);

        // 3) Alt sınıf
        switch (tip) {
            case "SOFOR" -> jdbcTemplate.update(
                    "INSERT INTO sofor (kullanici_id, ehliyet_sinifi, src_belge_no) VALUES (?, ?, ?)",
                    id, istek.ehliyetSinifi(), istek.srcBelgeNo().trim());
            case "MUAVIN" -> jdbcTemplate.update("INSERT INTO muavin (kullanici_id) VALUES (?)", id);
            case "GISE_GOREVLISI" -> subeyeYaz(
                    "INSERT INTO gise_gorevlisi (kullanici_id, sube_id) VALUES (?, ?)", id, istek.subeId());
            case "YONETICI" -> jdbcTemplate.update(
                    "INSERT INTO yonetici (kullanici_id, yetki_seviyesi) VALUES (?, ?)", id, istek.yetkiSeviyesi());
            default -> throw new IllegalStateException(tip);
        }

        return personel(id);
    }

    // ------------------------------------------------------------ Güncelleme

    @Transactional
    public PersonelResponse personelGuncelle(Integer id, PersonelGuncellemeIstegi istek, Integer islemiYapanId) {
        if (id.equals(islemiYapanId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Kendi bilgilerinizi Profil sayfasından güncelleyebilirsiniz");
        }
        // Satır kilitlenir: aynı personel aynı anda silinirse/güncellenirse ikinci işlem bekler
        List<String> tipler = jdbcTemplate.queryForList(
                "SELECT personel_tipi FROM personel WHERE kullanici_id = ? FOR UPDATE", String.class, id);
        if (tipler.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personel bulunamadı");
        }
        String tip = tipler.get(0);
        tipeOzelAlanlariDogrula(tip, istek.ehliyetSinifi(), istek.srcBelgeNo(), istek.subeId(), istek.yetkiSeviyesi());
        if (tip.equals("YONETICI")) {
            seviyeKontrolu(islemiYapanId, mevcutSeviye(id));        // hedef hesaba dokunabilir mi
            seviyeKontrolu(islemiYapanId, istek.yetkiSeviyesi());   // verilen seviye kendisinden düşük mü
        }

        jdbcTemplate.update("UPDATE kullanici SET ad = ?, soyad = ?, telefon = ? WHERE kullanici_id = ?",
                istek.ad().trim(), istek.soyad().trim(), bosIseNull(istek.telefon()), id);
        jdbcTemplate.update("UPDATE personel SET ise_giris_tarihi = ? WHERE kullanici_id = ?",
                istek.iseGirisTarihi(), id);

        switch (tip) {
            case "SOFOR" -> jdbcTemplate.update(
                    "UPDATE sofor SET ehliyet_sinifi = ?, src_belge_no = ? WHERE kullanici_id = ?",
                    istek.ehliyetSinifi(), istek.srcBelgeNo().trim(), id);
            case "MUAVIN" -> { /* tipe özel alan yok */ }
            case "GISE_GOREVLISI" -> subeyeYaz(
                    "UPDATE gise_gorevlisi SET sube_id = ? WHERE kullanici_id = ?", istek.subeId(), id);
            case "YONETICI" -> jdbcTemplate.update(
                    "UPDATE yonetici SET yetki_seviyesi = ? WHERE kullanici_id = ?", istek.yetkiSeviyesi(), id);
            default -> throw new IllegalStateException(tip);
        }

        return personel(id);
    }

    // -------------------------------------------------------- Şifre sıfırlama

    /*Yalnızca sisteme giriş yapabilen personel (gişe görevlisi, yönetici) için.
    Yönetici kendi şifresini buradan değiştiremez: Profil sayfası mevcut şifreyi doğrular,
    bu endpoint doğrulamaz; açık oturumu ele geçiren biri şifreyi bu yolla değiştiremesin.*/
    public void sifreSifirla(Integer id, String yeniSifre, Integer islemiYapanId) {
        if (id.equals(islemiYapanId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Kendi şifrenizi Profil sayfasından değiştirebilirsiniz");
        }
        List<String> tipler = jdbcTemplate.queryForList(
                "SELECT personel_tipi FROM personel WHERE kullanici_id = ?", String.class, id);
        if (tipler.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personel bulunamadı");
        }
        if (!tipler.get(0).equals("GISE_GOREVLISI") && !tipler.get(0).equals("YONETICI")) {
            hata("Şoför ve muavin sisteme giriş yapmadığı için şifreleri yoktur");
        }
        if (tipler.get(0).equals("YONETICI")) {
            seviyeKontrolu(islemiYapanId, mevcutSeviye(id));
        }
        jdbcTemplate.update("UPDATE kullanici SET sifre_hash = ? WHERE kullanici_id = ?",
                passwordEncoder.encode(yeniSifre), id);
    }

    // ----------------------------------------------------------------- Silme

    /*Tek bir DELETE ifadesi; cascade ile alt tablolar aynı ifadede silinir, ayrı transaction gerekmez.
    Hata sonrası mesaj için ek sorgu yapıldığından metot @Transactional değildir
    (PostgreSQL'de hata alan transaction'da başka sorgu çalıştırılamaz).*/
    public void personelSil(Integer id, Integer islemiYapanId) {
        if (id.equals(islemiYapanId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Kendi hesabınızı silemezsiniz");
        }
        Integer hedefSeviye = mevcutSeviye(id);
        if (hedefSeviye != null) {
            seviyeKontrolu(islemiYapanId, hedefSeviye);
        }
        try {
            // Yalnızca personel silinir; bu endpoint'ten müşteri hesabı silinemez
            int sayi = jdbcTemplate.update("""
                    DELETE FROM kullanici
                    WHERE kullanici_id = ?
                      AND EXISTS (SELECT 1 FROM personel p WHERE p.kullanici_id = ?)
                    """, id, id);
            if (sayi == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Personel bulunamadı");
            }
        } catch (DataIntegrityViolationException e) {
            throw jdbcTemplate.queryForObject("""
                    SELECT k.ad || ' ' || k.soyad AS ad_soyad,
                           COUNT(*) FILTER (WHERE s.sefer_durumu = 'AKTIF' AND s.kalkis_zamani > ?) AS gelecek,
                           COUNT(*) FILTER (WHERE s.sefer_durumu = 'IPTAL' OR s.kalkis_zamani <= ?) AS gecmis
                    FROM kullanici k
                    LEFT JOIN sefer s
                           ON s.muavin_id = k.kullanici_id
                           OR EXISTS (SELECT 1 FROM sefer_sofor ss
                                       WHERE ss.sefer_id = s.sefer_id AND ss.sofor_id = k.kullanici_id)
                    WHERE k.kullanici_id = ?
                    GROUP BY k.kullanici_id, k.ad, k.soyad
                    """, (rs, i) -> {
                        var bagli = SilmeMesaji.sirali();
                        bagli.put("gelecek sefer", rs.getInt("gelecek"));
                        bagli.put("geçmiş/iptal sefer", rs.getInt("gecmis"));
                        return SilmeMesaji.olustur(rs.getString("ad_soyad"), bagli,
                                "Sefer kaydı olan personel silinemez; gelecek seferlerde atamayı değiştirebilirsiniz.");
                    }, LocalDateTime.now(), LocalDateTime.now(), id);
        }
    }

    // -------------------------------------------------------------- Yardımcı

    private void tipeOzelAlanlariDogrula(String tip, String ehliyetSinifi, String srcBelgeNo,
            Integer subeId, Integer yetkiSeviyesi) {
        switch (tip) {
            case "SOFOR" -> {
                if (ehliyetSinifi == null || ehliyetSinifi.isBlank()) hata("Şoför için ehliyet sınıfı seçilmeli");
                if (srcBelgeNo == null || srcBelgeNo.isBlank()) hata("Şoför için SRC belge no girilmeli");
            }
            case "GISE_GOREVLISI" -> {
                if (subeId == null) hata("Gişe görevlisi için şube seçilmeli");
            }
            case "YONETICI" -> {
                if (yetkiSeviyesi == null) hata("Yönetici için yetki seviyesi seçilmeli");
                if (yetkiSeviyesi != 1 && yetkiSeviyesi != 2) {
                    hata("Yetki seviyesi 1 (şube yöneticisi) ya da 2 (genel yönetici) olmalı");
                }
            }
            default -> { /* MUAVIN: tipe özel alan yok */ }
        }
    }

    /*Yönetici hesabı üzerinde işlem: hedef seviye, işlemi yapanın seviyesinden düşük olmalı.
    Eşit seviye de reddedilir; aynı seviyedeki iki yönetici birbirini sistemden çıkaramasın.*/
    private void seviyeKontrolu(Integer islemiYapanId, int hedefSeviye) {
        Integer kendiSeviyesi = mevcutSeviye(islemiYapanId);
        if (kendiSeviyesi == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Yönetici kaydınız bulunamadı");
        }
        if (hedefSeviye >= kendiSeviyesi) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Yetki seviyeniz yeterli değil: yalnızca kendinizden düşük seviyedeki yöneticiler üzerinde işlem yapabilirsiniz");
        }
    }

    // Yönetici değilse null
    private Integer mevcutSeviye(Integer kullaniciId) {
        List<Integer> seviye = jdbcTemplate.queryForList(
                "SELECT yetki_seviyesi FROM yonetici WHERE kullanici_id = ?", Integer.class, kullaniciId);
        return seviye.isEmpty() ? null : seviye.get(0);
    }

    // Şube FK'si ihlal edilirse (şube yok / silinmiş) anlaşılır mesaj döner
    private void subeyeYaz(String sql, Object... parametreler) {
        try {
            jdbcTemplate.update(sql, parametreler);
        } catch (DataIntegrityViolationException e) {
            hata("Seçilen şube bulunamadı");
        }
    }

    private PersonelResponse personel(Integer id) {
        return jdbcTemplate.queryForObject(PERSONEL_SORGUSU + " WHERE p.kullanici_id = ?", this::personelOku, id);
    }

    private PersonelResponse personelOku(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new PersonelResponse(
                rs.getInt("kullanici_id"),
                rs.getString("ad"),
                rs.getString("soyad"),
                rs.getString("eposta"),
                rs.getString("telefon"),
                rs.getString("sicil_no"),
                rs.getDate("ise_giris_tarihi").toLocalDate(),
                rs.getString("personel_tipi"),
                rs.getString("ehliyet_sinifi"),
                rs.getString("src_belge_no"),
                rs.getObject("sube_id", Integer.class),
                rs.getString("sube_adi"),
                rs.getObject("yetki_seviyesi", Integer.class));
    }

    private static void hata(String mesaj) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, mesaj);
    }

    private static String bosIseNull(String deger) {
        return (deger == null || deger.isBlank()) ? null : deger.trim();
    }
}
