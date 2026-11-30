package com.otobusbileti.backend.dto;

import java.util.List;

public record SatinAlmaRequest(
        Long seferId,
        String odemeYontemi,    //"KREDI_KART" gibi
        List<YolcuBiletIstegi> yolcular
) {}