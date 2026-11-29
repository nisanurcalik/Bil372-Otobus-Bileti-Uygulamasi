package com.otobusbileti.backend.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.GiseDtolari.GunlukSatis;
import com.otobusbileti.backend.dto.GiseDtolari.Siparis;
import com.otobusbileti.backend.dto.GiseDtolari.Sube;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.service.GiseService;

/*Gişe görevlisi: gişeden bilet iptali ve şubenin günlük satış listesi.
/api/gise/** yalnızca GISE_GOREVLISI rolüne açıktır (SecurityConfig); şube token'daki kullanıcıdan bulunur.*/
@RestController
@RequestMapping("/api/gise")
public class GiseController {

    private final GiseService giseService;

    public GiseController(GiseService giseService) {
        this.giseService = giseService;
    }

    @GetMapping("/sube")
    public Sube sube(@AuthenticationPrincipal Jwt jwt) {
        return giseService.subesi(gorevliId(jwt));
    }

    // İptal ekranı: sipariş numarasıyla ya da bilet numarasıyla arama
    @GetMapping("/siparisler/{siparisId}")
    public Siparis siparis(@PathVariable Integer siparisId) {
        return giseService.siparisBul(siparisId);
    }

    @GetMapping("/biletler/{biletId}/siparis")
    public Siparis biletinSiparisi(@PathVariable Integer biletId) {
        return giseService.biletleSiparisBul(biletId);
    }

    @PostMapping("/siparisler/{siparisId}/iptal")
    public IptalSonucu iptal(@PathVariable Integer siparisId) {
        return giseService.iptalEt(siparisId);
    }

    // tarih verilmezse bugün (Türkiye saati)
    @GetMapping("/gunluk-satislar")
    public GunlukSatis gunlukSatislar(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tarih) {
        return giseService.gunlukSatislar(gorevliId(jwt), tarih);
    }

    private static Integer gorevliId(Jwt jwt) {
        return Integer.valueOf(jwt.getSubject());
    }
}
