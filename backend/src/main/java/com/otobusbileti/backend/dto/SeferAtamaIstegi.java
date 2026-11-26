package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotNull;

// Yönetici: planlanmış seferin şoför / muavin atamasını değiştirme
public record SeferAtamaIstegi(
        @NotNull(message = "Muavin seçilmeli")
        Integer muavinId,

        @NotNull(message = "1. şoför seçilmeli")
        Integer sofor1Id,

        Integer sofor2Id
) {}
