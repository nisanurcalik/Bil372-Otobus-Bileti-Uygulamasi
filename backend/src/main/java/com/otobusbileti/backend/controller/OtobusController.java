package com.otobusbileti.backend.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.KoltukResponse;
import com.otobusbileti.backend.dto.OtobusIstegi;
import com.otobusbileti.backend.dto.OtobusResponse;
import com.otobusbileti.backend.service.OtobusService;

import jakarta.validation.Valid;

/*Otobüs yönetimi (yalnızca YONETICI). Otobüs eklenince koltukları otomatik oluşturulur.*/
@RestController
@RequestMapping("/api/yonetici/otobusler")
@PreAuthorize("hasRole('YONETICI')")
public class OtobusController {

    private final OtobusService otobusService;

    public OtobusController(OtobusService otobusService) {
        this.otobusService = otobusService;
    }

    @GetMapping
    public List<OtobusResponse> otobusler() {
        return otobusService.otobusler();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OtobusResponse otobusEkle(@Valid @RequestBody OtobusIstegi istek) {
        return otobusService.otobusEkle(istek);
    }

    @GetMapping("/{id}/koltuklar")
    public List<KoltukResponse> koltuklar(@PathVariable Integer id) {
        return otobusService.koltuklar(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void otobusSil(@PathVariable Integer id) {
        otobusService.otobusSil(id);
    }
}
