package com.otobusbileti.backend.controller;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.GiseDtolari.GunlukSatis;
import com.otobusbileti.backend.dto.GiseDtolari.Siparis;
import com.otobusbileti.backend.dto.GiseDtolari.Sube;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.dto.SatinAlmaRequest;
import com.otobusbileti.backend.dto.SatinAlmaResponse;
import com.otobusbileti.backend.service.GiseService;

/*Gişe görevlisi: gişeden bilet satışı, bilet iptali ve şubenin günlük satış listesi.
/api/gise/** yalnızca GISE_GOREVLISI rolüne açıktır (SecurityConfig); şube token'daki kullanıcıdan bulunur.*/
@RestController
@RequestMapping("/api/gise")
@PreAuthorize("hasRole('GISE_GOREVLISI')")
public class GiseController {

    private final GiseService giseService;

    public GiseController(GiseService giseService) {
        this.giseService = giseService;
    }

    @GetMapping("/sube")
    public Sube sube(@AuthenticationPrincipal Jwt jwt) {
        return giseService.subesi(gorevliId(jwt));
    }

    //Gişeden bilet satışı (üye olan veya misafir yolcu, tek yön veya gidiş-dönüş, nakit veya kart)
    @PostMapping("/satis")
    @ResponseStatus(HttpStatus.CREATED)
    public SatinAlmaResponse satis(@AuthenticationPrincipal Jwt jwt, @RequestBody SatinAlmaRequest request) {
        return giseService.biletSat(gorevliId(jwt), request);
    }

    //Gişe görevlisinin TC ile kayıtlı üye yolcu bilgisini getirmesi
    @GetMapping("/uyeler/ara")
    public Map<String, Object> uyeAra(@RequestParam String tc) {
        return giseService.uyeBul(tc);
    }

    // İptal ekranı: sipariş numarasıyla ya da bilet numarasıyla arama
    // Yalnızca görevlinin şubesinde satılmış siparişler (GiseService)
    @GetMapping("/siparisler/{siparisId}")
    public Siparis siparis(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer siparisId) {
        return giseService.siparisBul(gorevliId(jwt), siparisId);
    }

    @GetMapping("/biletler/{biletId}/siparis")
    public Siparis biletinSiparisi(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer biletId) {
        return giseService.biletleSiparisBul(gorevliId(jwt), biletId);
    }

    @PostMapping("/siparisler/{siparisId}/iptal")
    public IptalSonucu iptal(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer siparisId) {
        return giseService.iptalEt(gorevliId(jwt), siparisId);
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