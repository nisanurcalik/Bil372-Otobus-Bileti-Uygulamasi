package com.otobusbileti.backend.dto;

public record TerminalResponse(
        Integer terminalId,
        Integer sehirId,
        String sehirAdi,
        String terminalAdi
) {}
