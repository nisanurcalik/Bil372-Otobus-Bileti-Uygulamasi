package com.otobusbileti.backend.service;

import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.otobusbileti.backend.dto.KullaniciBilgisi;

/*Giriş başarılı olunca kullanıcıya verilen JWT'yi üretir.
sub = kullanici_id, rol claim'i SecurityConfig'de ROLE_ yetkisine çevrilir.*/
@Service
public class TokenService {

    private final JwtEncoder jwtEncoder;
    private final Duration gecerlilik;

    public TokenService(JwtEncoder jwtEncoder, @Value("${jwt.gecerlilik-saat}") long gecerlilikSaat) {
        this.jwtEncoder = jwtEncoder;
        this.gecerlilik = Duration.ofHours(gecerlilikSaat);
    }

    public String uret(KullaniciBilgisi kullanici) {
        Instant simdi = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("otobusbileti")
                .issuedAt(simdi)
                .expiresAt(simdi.plus(gecerlilik))
                .subject(String.valueOf(kullanici.kullaniciId()))
                .claim("eposta", kullanici.eposta())
                .claim("rol", kullanici.rol())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
