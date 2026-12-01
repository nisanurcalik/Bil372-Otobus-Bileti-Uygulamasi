package com.otobusbileti.backend.dto;

/*Giriş yapan kullanıcının ekranda gösterilecek bilgileri.
rol: MUSTERI | GISE_GOREVLISI | YONETICI (frontend menüyü buna göre seçer)
tcKimlikNo: KVKK gereği maskeli döner (örn. 182******90); hesapta TC yoksa null
cinsiyet: 'E' | 'K' | null*/
public record KullaniciBilgisi(
        Integer kullaniciId,
        String ad,
        String soyad,
        String eposta,
        String telefon,
        String rol,
        String tcKimlikNo,
        String cinsiyet
) {
    // Token üretimi ve testler gibi TC/cinsiyet gerekmeyen yerler için
    public KullaniciBilgisi(Integer kullaniciId, String ad, String soyad, String eposta, String telefon, String rol) {
        this(kullaniciId, ad, soyad, eposta, telefon, rol, null, null);
    }

    public static String tcMaskele(String tc) {
        return (tc == null || tc.length() != 11) ? null : tc.substring(0, 3) + "******" + tc.substring(9);
    }
}
