package com.otobusbileti.backend.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.RaporDtolari.AylikCiro;
import com.otobusbileti.backend.dto.RaporDtolari.PopulerGuzergah;
import com.otobusbileti.backend.dto.RaporDtolari.SeferDoluluk;
import com.otobusbileti.backend.dto.RaporDtolari.SeferPuan;
import com.otobusbileti.backend.dto.RaporDtolari.SubeSatis;
import com.otobusbileti.backend.service.RaporService;

/*Yönetici raporları (kapsam 29–33). /api/yonetici/** yalnızca YONETICI rolüne açıktır (SecurityConfig).*/
@RestController
@RequestMapping("/api/yonetici/raporlar")
@PreAuthorize("hasRole('YONETICI')")
public class RaporController {

    private final RaporService raporService;

    public RaporController(RaporService raporService) {
        this.raporService = raporService;
    }

    // Tarih verilmezse son 30 gün ile önümüzdeki 30 gün; aralık en fazla 1 yıl
    @GetMapping("/sefer-doluluk")
    public List<SeferDoluluk> seferDoluluk(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate baslangic,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate bitis,
            @RequestParam(required = false) Integer guzergahId) {
        LocalDate bas = baslangic != null ? baslangic : LocalDate.now().minusDays(30);
        LocalDate son = bitis != null ? bitis : LocalDate.now().plusDays(30);
        if (son.isBefore(bas) || bas.plusYears(1).isBefore(son)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tarih aralığı geçersiz (en fazla 1 yıl)");
        }
        return raporService.seferDoluluk(bas, son, guzergahId);
    }

    @GetMapping("/aylik-ciro")
    public List<AylikCiro> aylikCiro() {
        return raporService.aylikCiro();
    }

    @GetMapping("/populer-guzergahlar")
    public List<PopulerGuzergah> populerGuzergahlar(@RequestParam(defaultValue = "10") int limit) {
        return raporService.populerGuzergahlar(limit);
    }

    @GetMapping("/sube-satislari")
    public List<SubeSatis> subeSatislari() {
        return raporService.subeSatislari();
    }

    @GetMapping("/sefer-puanlari")
    public List<SeferPuan> seferPuanlari(@RequestParam(required = false) Integer guzergahId,
                                         @RequestParam(defaultValue = "50") int limit) {
        return raporService.seferPuanlari(guzergahId, limit);
    }
}
