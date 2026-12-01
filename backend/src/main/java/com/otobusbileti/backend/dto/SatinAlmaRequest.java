package com.otobusbileti.backend.dto;

import java.util.List;

public record SatinAlmaRequest(
        Long seferId,
        String odemeYontemi,    //"KREDI_KART" gibi
        List<YolcuBiletIstegi> yolcular,
        Long donusSeferId,
        List<YolcuBiletIstegi> donusYolcular,
        String uyeTc
) {
    //mevcut tek yön/test çağrılarıyla tam geriye dönük uyumluluk
    public SatinAlmaRequest(Long seferId, String odemeYontemi, List<YolcuBiletIstegi> yolcular) {
        this(seferId, odemeYontemi, yolcular, null, null, null);
    }
}