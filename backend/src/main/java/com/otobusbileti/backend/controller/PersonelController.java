package com.otobusbileti.backend.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.PersonelGuncellemeIstegi;
import com.otobusbileti.backend.dto.PersonelIstegi;
import com.otobusbileti.backend.dto.PersonelResponse;
import com.otobusbileti.backend.dto.SifreSifirlamaIstegi;
import com.otobusbileti.backend.service.PersonelService;

import jakarta.validation.Valid;

/*Personel kaydı. /api/yonetici/** yalnızca YONETICI rolüne açıktır (SecurityConfig).*/
@RestController
@RequestMapping("/api/yonetici/personel")
@PreAuthorize("hasRole('YONETICI')")
public class PersonelController {

    private final PersonelService personelService;

    public PersonelController(PersonelService personelService) {
        this.personelService = personelService;
    }

    // tip: SOFOR | MUAVIN | GISE_GOREVLISI | YONETICI (verilmezse hepsi)
    @GetMapping
    public List<PersonelResponse> personeller(@RequestParam(required = false) String tip) {
        return personelService.personeller(tip);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PersonelResponse personelEkle(@Valid @RequestBody PersonelIstegi istek, @AuthenticationPrincipal Jwt jwt) {
        return personelService.personelEkle(istek, Integer.valueOf(jwt.getSubject()));
    }

    // Yönetici hesaplarında yetki seviyesi kuralı geçerli (PersonelService)
    @PutMapping("/{id}")
    public PersonelResponse personelGuncelle(@PathVariable Integer id,
            @Valid @RequestBody PersonelGuncellemeIstegi istek, @AuthenticationPrincipal Jwt jwt) {
        return personelService.personelGuncelle(id, istek, Integer.valueOf(jwt.getSubject()));
    }

    // Gişe görevlisi / yönetici için; yönetici kendi şifresini Profil'den değiştirir
    @PutMapping("/{id}/sifre")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sifreSifirla(@PathVariable Integer id, @Valid @RequestBody SifreSifirlamaIstegi istek,
            @AuthenticationPrincipal Jwt jwt) {
        personelService.sifreSifirla(id, istek.yeniSifre(), Integer.valueOf(jwt.getSubject()));
    }

    // Yönetici kendi hesabını silemez; kimlik token'dan alınır
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void personelSil(@PathVariable Integer id, @AuthenticationPrincipal Jwt jwt) {
        personelService.personelSil(id, Integer.valueOf(jwt.getSubject()));
    }
}
