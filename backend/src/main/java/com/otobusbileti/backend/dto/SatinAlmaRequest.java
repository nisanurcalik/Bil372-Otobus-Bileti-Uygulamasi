package com.otobusbileti.backend.dto;

import java.util.List;

public record SatinAlmaRequest(
        Long seferId,
        Integer musteriId,      //Misafir kullanıcı ise null gelebilir
        String odemeYontemi,    //"KREDI_KART" gibi
        List<YolcuBiletIstegi> yolcular
) {}