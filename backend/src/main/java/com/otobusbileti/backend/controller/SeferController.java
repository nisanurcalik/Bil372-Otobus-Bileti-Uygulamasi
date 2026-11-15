package com.otobusbileti.backend.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.SeferAramaResponse;
import com.otobusbileti.backend.service.SeferService;
import com.otobusbileti.backend.dto.SehirResponse;

@RestController
@RequestMapping("/api/seferler")
@CrossOrigin(origins = "*")
public class SeferController {

    private final SeferService seferService;

    public SeferController(SeferService seferService) {
        this.seferService = seferService;
    }

    @GetMapping("/ara")
    public List<SeferAramaResponse> seferAra(
            @RequestParam Integer kalkisSehirId,
            @RequestParam Integer varisSehirId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tarih) {
        return seferService.seferAra(kalkisSehirId, varisSehirId, tarih);
    }

    @GetMapping("/sehirler")
    public List<SehirResponse> sehirleriGetir() {
        return seferService.sehirleriGetir();
    }
}
