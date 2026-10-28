package com.otobusbileti.backend.controller;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/*Hataları frontend'in doğrudan gösterebileceği tek biçimde döner: { "mesaj": "..." }*/
@RestControllerAdvice
public class HataYoneticisi {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> durumHatasi(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("mesaj", String.valueOf(e.getReason())));
    }

    // @Valid kontrolünden geçemeyen istek: ilk hatalı alanın mesajı
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> dogrulamaHatasi(MethodArgumentNotValidException e) {
        String mesaj = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(hata -> hata.getDefaultMessage())
                .orElse("Geçersiz istek");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("mesaj", mesaj));
    }
}
