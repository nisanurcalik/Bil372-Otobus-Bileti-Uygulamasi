package com.otobusbileti.backend.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.GuzergahIstegi;
import com.otobusbileti.backend.dto.GuzergahResponse;
import com.otobusbileti.backend.service.GuzergahService;

import jakarta.validation.Valid;

/*Güzergah yönetimi (yalnızca YONETICI, bkz. SecurityConfig).*/
@RestController
@RequestMapping("/api/yonetici/guzergahlar")
@PreAuthorize("hasRole('YONETICI')")
public class GuzergahController {

    private final GuzergahService guzergahService;

    public GuzergahController(GuzergahService guzergahService) {
        this.guzergahService = guzergahService;
    }

    @GetMapping
    public List<GuzergahResponse> guzergahlar() {
        return guzergahService.guzergahlar();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GuzergahResponse guzergahEkle(@Valid @RequestBody GuzergahIstegi istek) {
        return guzergahService.guzergahEkle(istek);
    }

    @PutMapping("/{id}")
    public GuzergahResponse guzergahGuncelle(@PathVariable Integer id, @Valid @RequestBody GuzergahIstegi istek) {
        return guzergahService.guzergahGuncelle(id, istek);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void guzergahSil(@PathVariable Integer id) {
        guzergahService.guzergahSil(id);
    }
}
