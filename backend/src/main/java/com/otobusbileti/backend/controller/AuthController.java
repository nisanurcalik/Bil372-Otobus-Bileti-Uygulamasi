package com.otobusbileti.backend.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.GirisIstegi;
import com.otobusbileti.backend.dto.GirisYaniti;
import com.otobusbileti.backend.dto.KayitIstegi;
import com.otobusbileti.backend.dto.KullaniciBilgisi;
import com.otobusbileti.backend.dto.ProfilIstegi;
import com.otobusbileti.backend.dto.SifreDegistirmeIstegi;
import com.otobusbileti.backend.service.AuthService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/giris")
    public GirisYaniti giris(@Valid @RequestBody GirisIstegi istek) {
        return authService.giris(istek);
    }

    // Kayıt olan müşteri doğrudan oturum açmış sayılır (token döner)
    @PostMapping("/kayit")
    @ResponseStatus(HttpStatus.CREATED)
    public GirisYaniti kayit(@Valid @RequestBody KayitIstegi istek) {
        return authService.kayit(istek);
    }

    // Token geçerliyse sahibinin güncel bilgilerini döner (sayfa yenilendiğinde kullanılır)
    @GetMapping("/ben")
    public KullaniciBilgisi ben(@AuthenticationPrincipal Jwt jwt) {
        return authService.bilgi(Integer.valueOf(jwt.getSubject()));
    }

    // Profil ve şifre: giriş yapmış her rol kendi hesabını günceller (kimlik token'dan alınır)
    @PutMapping("/profil")
    public KullaniciBilgisi profilGuncelle(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ProfilIstegi istek) {
        return authService.profilGuncelle(Integer.valueOf(jwt.getSubject()), istek);
    }

    @PutMapping("/sifre")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sifreDegistir(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SifreDegistirmeIstegi istek) {
        authService.sifreDegistir(Integer.valueOf(jwt.getSubject()), istek);
    }
}
