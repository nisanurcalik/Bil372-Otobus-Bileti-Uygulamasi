package com.otobusbileti.backend.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

/*Yönetici: personel bilgisi güncelleme.
E-posta ve personel tipi değiştirilemez (tip değişimi disjoint hiyerarşide alt tablo satırını
silip yenisini eklemek demektir; yanlış tiple kaydedilen personel silinip yeniden eklenir).
Tipe özel alanlar personelin mevcut tipine göre serviste kontrol edilir.*/
public record PersonelGuncellemeIstegi(
        @NotBlank(message = "Ad boş olamaz")
        @Size(max = 50, message = "Ad en fazla 50 karakter olabilir")
        String ad,

        @NotBlank(message = "Soyad boş olamaz")
        @Size(max = 50, message = "Soyad en fazla 50 karakter olabilir")
        String soyad,

        @Pattern(regexp = "^$|^0[0-9]{10}$", message = "Telefon 0 ile başlayan 11 haneli olmalı")
        String telefon,

        @NotNull(message = "İşe giriş tarihi girilmeli")
        @PastOrPresent(message = "İşe giriş tarihi ileri bir tarih olamaz")
        LocalDate iseGirisTarihi,

        @Pattern(regexp = "^$|^(D1|D|D1E|DE)$", message = "Ehliyet sınıfı D1, D, D1E ya da DE olmalı")
        String ehliyetSinifi,

        @Size(max = 20, message = "SRC belge no en fazla 20 karakter olabilir")
        String srcBelgeNo,

        Integer subeId,

        @Min(value = 1, message = "Yetki seviyesi 1 (şube yöneticisi) ya da 2 (genel yönetici) olmalı")
        @Max(value = 2, message = "Yetki seviyesi 1 (şube yöneticisi) ya da 2 (genel yönetici) olmalı")
        Integer yetkiSeviyesi
) {}
