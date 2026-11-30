package com.otobusbileti.backend.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.BiletDetay;
import com.otobusbileti.backend.dto.BiletOzeti;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.service.BiletPdfService;
import com.otobusbileti.backend.service.BiletService;

/*Müşteri: Biletlerim, bilet detayı, PDF indirme ve bilet iptali.
/api/musteri/** yalnızca MUSTERI rolüne açıktır (SecurityConfig); müşteri id'si token'dan (sub) alınır,
istekten alınmaz. Böylece kimse başkasının biletini numarasıyla isteyemez.*/
@RestController
@RequestMapping("/api/musteri/biletler")
@PreAuthorize("hasRole('MUSTERI')")
public class BiletController {

    private final BiletService biletService;
    private final BiletPdfService pdfService;

    public BiletController(BiletService biletService, BiletPdfService pdfService) {
        this.biletService = biletService;
        this.pdfService = pdfService;
    }

    @GetMapping
    public List<BiletOzeti> biletlerim(@AuthenticationPrincipal Jwt jwt) {
        return biletService.biletlerim(musteriId(jwt));
    }

    @GetMapping("/{id}")
    public BiletDetay detay(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer id) {
        return biletService.detay(musteriId(jwt), id);
    }

    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer id) {
        byte[] pdf = pdfService.olustur(biletService.pdfIcinDetay(musteriId(jwt), id));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("bilet-" + id + ".pdf").build().toString())
                .body(pdf);
    }

    // Biletin siparişi komple iptal edilir (gidiş-dönüşte iki ayak birlikte); ödeme IADE_EDILDI olur
    @PostMapping("/{id}/iptal")
    public IptalSonucu iptal(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer id) {
        return biletService.iptalEt(musteriId(jwt), id);
    }

    private static Integer musteriId(Jwt jwt) {
        return Integer.valueOf(jwt.getSubject());
    }
}
