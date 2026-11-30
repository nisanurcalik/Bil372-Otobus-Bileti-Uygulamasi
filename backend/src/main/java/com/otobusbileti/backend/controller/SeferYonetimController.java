package com.otobusbileti.backend.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.PersonelOzeti;
import com.otobusbileti.backend.dto.SeferAtamaIstegi;
import com.otobusbileti.backend.dto.SeferIptalResponse;
import com.otobusbileti.backend.dto.SeferPlanIstegi;
import com.otobusbileti.backend.dto.YonetimSeferResponse;
import com.otobusbileti.backend.service.SeferYonetimService;

import jakarta.validation.Valid;

/*Sefer planlama, şoför/muavin atama ve sefer iptali (yalnızca YONETICI, bkz. SecurityConfig).
Müşterinin sefer araması ayrıdır: /api/seferler (SeferController).*/
@RestController
@RequestMapping("/api/yonetici")
@PreAuthorize("hasRole('YONETICI')")
public class SeferYonetimController {

    private final SeferYonetimService seferYonetimService;

    public SeferYonetimController(SeferYonetimService seferYonetimService) {
        this.seferYonetimService = seferYonetimService;
    }

    // tarih verilmezse bugünün seferleri
    @GetMapping("/seferler")
    public List<YonetimSeferResponse> seferler(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tarih,
            @RequestParam(required = false) Integer guzergahId) {
        return seferYonetimService.seferler(tarih, guzergahId);
    }

    @PostMapping("/seferler")
    @ResponseStatus(HttpStatus.CREATED)
    public YonetimSeferResponse seferPlanla(@Valid @RequestBody SeferPlanIstegi istek) {
        return seferYonetimService.seferPlanla(istek);
    }

    @PutMapping("/seferler/{id}/atama")
    public YonetimSeferResponse atamaGuncelle(@PathVariable Integer id, @Valid @RequestBody SeferAtamaIstegi istek) {
        return seferYonetimService.atamaGuncelle(id, istek);
    }

    @PostMapping("/seferler/{id}/iptal")
    public SeferIptalResponse seferIptal(@PathVariable Integer id) {
        return seferYonetimService.seferIptal(id);
    }

    // Planlama/atama formundaki seçim listeleri
    @GetMapping("/soforler")
    public List<PersonelOzeti> soforler() {
        return seferYonetimService.soforler();
    }

    @GetMapping("/muavinler")
    public List<PersonelOzeti> muavinler() {
        return seferYonetimService.muavinler();
    }
}
