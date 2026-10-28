package com.otobusbileti.backend.service;

/*Giriş, müşteri kaydı ve oturumdaki kullanıcının bilgileri.
Rol, specialization hierarchy'den çıkarılır:
  kullanici_tipi = MUSTERI                      → MUSTERI
  personel_tipi  = GISE_GOREVLISI | YONETICI    → aynı adla
  personel_tipi  = SOFOR | MUAVIN               → sisteme giriş yapamaz (rol null)*/

import java.util.List;
import java.util.Locale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.GirisIstegi;
import com.otobusbileti.backend.dto.GirisYaniti;
import com.otobusbileti.backend.dto.KayitIstegi;
import com.otobusbileti.backend.dto.KullaniciBilgisi;

@Service
public class AuthService {

    private static final String KULLANICI_SORGUSU = """
            SELECT k.kullanici_id, k.ad, k.soyad, k.eposta, k.telefon, k.sifre_hash,
                   CASE
                       WHEN k.kullanici_tipi = 'MUSTERI' THEN 'MUSTERI'
                       WHEN p.personel_tipi IN ('GISE_GOREVLISI', 'YONETICI') THEN p.personel_tipi
                   END AS rol
            FROM kullanici k
            LEFT JOIN personel p ON p.kullanici_id = k.kullanici_id
            """;

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;

    public AuthService(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder, TokenService tokenService) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
    }

    // Sorgudan dönen satır: bilgiler + şifre hash'i (hash yalnızca serviste kalır, dışarı verilmez)
    private record KullaniciKaydi(KullaniciBilgisi bilgi, String sifreHash) {}

    public GirisYaniti giris(GirisIstegi istek) {
        KullaniciKaydi kayit = epostaIleBul(istek.eposta());

        // Kullanıcı yok ya da şifre yanlış: hangisi olduğunu belli etmeyiz
        if (kayit == null || !passwordEncoder.matches(istek.sifre(), kayit.sifreHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "E-posta veya şifre hatalı");
        }
        if (kayit.bilgi().rol() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bu hesap sisteme giriş yapamaz");
        }
        return new GirisYaniti(tokenService.uret(kayit.bilgi()), kayit.bilgi());
    }

    // kullanici ve musteri satırları tek transaction'da eklenir; biri başarısız olursa ikisi de geri alınır
    @Transactional
    public GirisYaniti kayit(KayitIstegi istek) {
        String eposta = normalize(istek.eposta());
        String telefon = (istek.telefon() == null || istek.telefon().isBlank()) ? null : istek.telefon().trim();

        Integer kullaniciId;
        try {
            kullaniciId = jdbcTemplate.queryForObject("""
                    INSERT INTO kullanici (ad, soyad, eposta, sifre_hash, telefon, kullanici_tipi)
                    VALUES (?, ?, ?, ?, ?, 'MUSTERI')
                    RETURNING kullanici_id
                    """, Integer.class,
                    istek.ad().trim(), istek.soyad().trim(), eposta,
                    passwordEncoder.encode(istek.sifre()), telefon);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bu e-posta adresiyle kayıtlı bir hesap var");
        }
        jdbcTemplate.update("INSERT INTO musteri (kullanici_id) VALUES (?)", kullaniciId);

        KullaniciBilgisi bilgi = new KullaniciBilgisi(
                kullaniciId, istek.ad().trim(), istek.soyad().trim(), eposta, telefon, "MUSTERI");
        return new GirisYaniti(tokenService.uret(bilgi), bilgi);
    }

    public KullaniciBilgisi bilgi(Integer kullaniciId) {
        List<KullaniciKaydi> sonuc = jdbcTemplate.query(
                KULLANICI_SORGUSU + " WHERE k.kullanici_id = ?", this::satiriOku, kullaniciId);
        if (sonuc.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Kullanıcı bulunamadı");
        }
        return sonuc.get(0).bilgi();
    }

    private KullaniciKaydi epostaIleBul(String eposta) {
        List<KullaniciKaydi> sonuc = jdbcTemplate.query(
                KULLANICI_SORGUSU + " WHERE lower(k.eposta) = ?", this::satiriOku, normalize(eposta));
        return sonuc.isEmpty() ? null : sonuc.get(0);
    }

    private KullaniciKaydi satiriOku(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        KullaniciBilgisi bilgi = new KullaniciBilgisi(
                rs.getInt("kullanici_id"),
                rs.getString("ad"),
                rs.getString("soyad"),
                rs.getString("eposta"),
                rs.getString("telefon"),
                rs.getString("rol"));
        return new KullaniciKaydi(bilgi, rs.getString("sifre_hash"));
    }

    private static String normalize(String eposta) {
        return eposta.trim().toLowerCase(Locale.ROOT);
    }
}
