package com.otobusbileti.backend.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.SatinAlmaRequest;
import com.otobusbileti.backend.dto.SatinAlmaResponse;
import com.otobusbileti.backend.service.SatinAlmaService;

/*Müşteri: online bilet satın alma. Online satın alma yalnızca üyelere açıktır.
/api/musteri/** yalnızca MUSTERI rolüne açıktır (SecurityConfig); müşteri id'si token'dan (sub) alınır,
istekten alınmaz. Böylece kimse başkası adına sipariş oluşturamaz.*/
@RestController
@RequestMapping("/api/musteri")
@PreAuthorize("hasRole('MUSTERI')")
public class SatinAlmaController {

    private final SatinAlmaService satinAlmaService;

    public SatinAlmaController(SatinAlmaService satinAlmaService) {
        this.satinAlmaService = satinAlmaService;
    }

    // Sipariş, Bilet ve Ödeme kayıtlarını tek transaction içinde oluşturur
    @PostMapping("/satin-al")
    @ResponseStatus(HttpStatus.CREATED)
    public SatinAlmaResponse biletSatinAl(@AuthenticationPrincipal Jwt jwt, @RequestBody SatinAlmaRequest request) {
        return satinAlmaService.biletSatinAl(Integer.valueOf(jwt.getSubject()), request);
    }
}
