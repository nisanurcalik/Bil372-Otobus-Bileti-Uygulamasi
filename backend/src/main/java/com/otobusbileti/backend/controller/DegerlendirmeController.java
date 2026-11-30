package com.otobusbileti.backend.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.DegerlendirmeIstegi;
import com.otobusbileti.backend.dto.DegerlendirmeResponse;
import com.otobusbileti.backend.service.DegerlendirmeService;

import jakarta.validation.Valid;

/*Müşteri: seyahat ettiği sefere puan ve yorum verme.
/api/musteri/** yalnızca MUSTERI rolüne açıktır; müşteri id'si token'dan alınır.
PUT hem ilk kaydı hem güncellemeyi yapar (bir müşteri bir sefere tek değerlendirme).*/
@RestController
@RequestMapping("/api/musteri/degerlendirmeler")
@PreAuthorize("hasRole('MUSTERI')")
public class DegerlendirmeController {

    private final DegerlendirmeService degerlendirmeService;

    public DegerlendirmeController(DegerlendirmeService degerlendirmeService) {
        this.degerlendirmeService = degerlendirmeService;
    }

    // Değerlendirme yoksa 204
    @GetMapping("/{seferId}")
    public ResponseEntity<DegerlendirmeResponse> getir(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer seferId) {
        DegerlendirmeResponse d = degerlendirmeService.getir(Integer.valueOf(jwt.getSubject()), seferId);
        return d == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(d);
    }

    @PutMapping("/{seferId}")
    public DegerlendirmeResponse kaydet(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer seferId,
                                        @Valid @RequestBody DegerlendirmeIstegi istek) {
        return degerlendirmeService.kaydet(Integer.valueOf(jwt.getSubject()), seferId, istek);
    }
}
