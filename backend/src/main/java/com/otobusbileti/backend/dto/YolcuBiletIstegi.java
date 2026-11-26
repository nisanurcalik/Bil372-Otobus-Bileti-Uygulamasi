package com.otobusbileti.backend.dto;

public record YolcuBiletIstegi(
        Integer koltukNo,
        String yolcuAdSoyad,
        String yolcuTc,
        String cinsiyet
) {}