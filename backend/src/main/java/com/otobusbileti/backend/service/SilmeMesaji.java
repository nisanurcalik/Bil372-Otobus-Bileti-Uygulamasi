package com.otobusbileti.backend.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/*RESTRICT nedeniyle silinemeyen kayıt için bilgilendirici 409 mesajı üretir.
Örnek: "İstanbul silinemez: 2 terminal ve 2 şube bağlı. Önce bunları silin."
Sayılar, silme reddedildikten sonra ayrı COUNT sorgularıyla bulunur.*/
final class SilmeMesaji {

    private SilmeMesaji() {}

    /**
     * @param ad       silinmek istenen kaydın adı (ör. "İstanbul")
     * @param baglilar etiket → adet, gösterim sırasıyla (ör. "terminal" → 2); 0 olanlar yazılmaz
     * @param sonEk    mesajın sonuna eklenecek cümle (ör. "Önce bunları silin.")
     */
    static ResponseStatusException olustur(String ad, Map<String, Integer> baglilar, String sonEk) {
        List<String> parcalar = new ArrayList<>();
        baglilar.forEach((etiket, adet) -> {
            if (adet != null && adet > 0) parcalar.add(adet + " " + etiket);
        });

        String mesaj = parcalar.isEmpty()
                ? ad + " silinemez: bağlı kayıtları var. " + sonEk
                : ad + " silinemez: " + birlestir(parcalar) + " bağlı. " + sonEk;
        return new ResponseStatusException(HttpStatus.CONFLICT, mesaj);
    }

    static Map<String, Integer> sirali() {
        return new LinkedHashMap<>();
    }

    // ["2 terminal", "3 şube", "1 güzergah"] → "2 terminal, 3 şube ve 1 güzergah"
    private static String birlestir(List<String> p) {
        if (p.size() == 1) return p.get(0);
        return String.join(", ", p.subList(0, p.size() - 1)) + " ve " + p.get(p.size() - 1);
    }
}
