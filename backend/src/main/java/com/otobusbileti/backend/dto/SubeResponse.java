package com.otobusbileti.backend.dto;

public record SubeResponse(
        Integer subeId,
        Integer terminalId,
        String terminalAdi,
        String sehirAdi,
        String subeAdi,
        String telefon
) {}
