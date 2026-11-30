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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.otobusbileti.backend.dto.SehirIstegi;
import com.otobusbileti.backend.dto.SehirResponse;
import com.otobusbileti.backend.dto.SubeIstegi;
import com.otobusbileti.backend.dto.SubeResponse;
import com.otobusbileti.backend.dto.TerminalIstegi;
import com.otobusbileti.backend.dto.TerminalResponse;
import com.otobusbileti.backend.service.TanimService;

import jakarta.validation.Valid;

/*Şehir / terminal / şube yönetimi. /api/yonetici/** yalnızca YONETICI rolüne açıktır (SecurityConfig).*/
@RestController
@RequestMapping("/api/yonetici")
@PreAuthorize("hasRole('YONETICI')")
public class TanimController {

    private final TanimService tanimService;

    public TanimController(TanimService tanimService) {
        this.tanimService = tanimService;
    }

    // ---- Şehir
    @GetMapping("/sehirler")
    public List<SehirResponse> sehirler() {
        return tanimService.sehirler();
    }

    @PostMapping("/sehirler")
    @ResponseStatus(HttpStatus.CREATED)
    public SehirResponse sehirEkle(@Valid @RequestBody SehirIstegi istek) {
        return tanimService.sehirEkle(istek);
    }

    @PutMapping("/sehirler/{id}")
    public SehirResponse sehirGuncelle(@PathVariable Integer id, @Valid @RequestBody SehirIstegi istek) {
        return tanimService.sehirGuncelle(id, istek);
    }

    @DeleteMapping("/sehirler/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sehirSil(@PathVariable Integer id) {
        tanimService.sehirSil(id);
    }

    // ---- Terminal
    @GetMapping("/terminaller")
    public List<TerminalResponse> terminaller(@RequestParam(required = false) Integer sehirId) {
        return tanimService.terminaller(sehirId);
    }

    @PostMapping("/terminaller")
    @ResponseStatus(HttpStatus.CREATED)
    public TerminalResponse terminalEkle(@Valid @RequestBody TerminalIstegi istek) {
        return tanimService.terminalEkle(istek);
    }

    @PutMapping("/terminaller/{id}")
    public TerminalResponse terminalGuncelle(@PathVariable Integer id, @Valid @RequestBody TerminalIstegi istek) {
        return tanimService.terminalGuncelle(id, istek);
    }

    @DeleteMapping("/terminaller/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void terminalSil(@PathVariable Integer id) {
        tanimService.terminalSil(id);
    }

    // ---- Şube
    @GetMapping("/subeler")
    public List<SubeResponse> subeler() {
        return tanimService.subeler();
    }

    @PostMapping("/subeler")
    @ResponseStatus(HttpStatus.CREATED)
    public SubeResponse subeEkle(@Valid @RequestBody SubeIstegi istek) {
        return tanimService.subeEkle(istek);
    }

    @PutMapping("/subeler/{id}")
    public SubeResponse subeGuncelle(@PathVariable Integer id, @Valid @RequestBody SubeIstegi istek) {
        return tanimService.subeGuncelle(id, istek);
    }

    @DeleteMapping("/subeler/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subeSil(@PathVariable Integer id) {
        tanimService.subeSil(id);
    }
}
