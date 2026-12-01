package com.otobusbileti.backend.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

/*Yönetici: yeni personel kaydı.
Ortak alanlar her tip için zorunludur; tipe özel alanlar serviste personelTipi'ne göre kontrol edilir:
  SOFOR          → ehliyetSinifi, srcBelgeNo
  MUAVIN         → ek alan yok
  GISE_GOREVLISI → subeId, sifre
  YONETICI       → yetkiSeviyesi, sifre
Şifre yalnızca sisteme giriş yapabilen tipler (gişe görevlisi, yönetici) için istenir.
Sicil no istekte yoktur; kullanici_id'den otomatik üretilir.*/
public record PersonelIstegi(
        @NotBlank(message = "Ad boş olamaz")
        @Size(max = 50, message = "Ad en fazla 50 karakter olabilir")
        String ad,

        @NotBlank(message = "Soyad boş olamaz")
        @Size(max = 50, message = "Soyad en fazla 50 karakter olabilir")
        String soyad,

        @NotBlank(message = "E-posta boş olamaz")
        @Email(message = "Geçerli bir e-posta adresi girin")
        @Size(max = 100, message = "E-posta en fazla 100 karakter olabilir")
        String eposta,

        @Pattern(regexp = "^$|^0[0-9]{10}$", message = "Telefon 0 ile başlayan 11 haneli olmalı")
        String telefon,

        @NotNull(message = "İşe giriş tarihi girilmeli")
        @PastOrPresent(message = "İşe giriş tarihi ileri bir tarih olamaz")
        LocalDate iseGirisTarihi,

        @NotBlank(message = "Personel tipi seçilmeli")
        @Pattern(regexp = "SOFOR|MUAVIN|GISE_GOREVLISI|YONETICI", message = "Geçersiz personel tipi")
        String personelTipi,

        @Size(max = 72, message = "Şifre en fazla 72 karakter olabilir")
        String sifre,

        @Pattern(regexp = "^$|^(D1|D|D1E|DE)$", message = "Ehliyet sınıfı D1, D, D1E ya da DE olmalı")
        String ehliyetSinifi,

        @Size(max = 20, message = "SRC belge no en fazla 20 karakter olabilir")
        String srcBelgeNo,

        Integer subeId,

        @Min(value = 1, message = "Yetki seviyesi 1 (şube yöneticisi) ya da 2 (genel yönetici) olmalı")
        @Max(value = 2, message = "Yetki seviyesi 1 (şube yöneticisi) ya da 2 (genel yönetici) olmalı")
        Integer yetkiSeviyesi
) {}
