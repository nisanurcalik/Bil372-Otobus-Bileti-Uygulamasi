package com.otobusbileti.backend.dto;

public record SeferKoltukResponse(
        Integer koltukNo,
        String koltukTipi,
        String koltukDuzeni,
        boolean dolu,
        String cinsiyet
) {}