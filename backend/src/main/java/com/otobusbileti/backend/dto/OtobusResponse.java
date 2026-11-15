package com.otobusbileti.backend.dto;

// koltukSayisi tabloda saklanmaz, koltuk satırları sayılarak hesaplanır
public record OtobusResponse(
        Integer otobusId,
        String plaka,
        String model,
        String koltukDuzeni,
        Integer koltukSayisi
) {}
