package com.otobusbileti.backend.dto;

public record GuzergahResponse(
        Integer guzergahId,
        String guzergahAdi,
        Integer kalkisTerminalId,
        String kalkisTerminalAdi,
        String kalkisSehirAdi,
        Integer varisTerminalId,
        String varisTerminalAdi,
        String varisSehirAdi,
        Integer tahminiSure,
        Integer mesafeKm,
        Integer seferSayisi
) {}
