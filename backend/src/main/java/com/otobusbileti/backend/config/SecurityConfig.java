package com.otobusbileti.backend.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

import jakarta.servlet.http.HttpServletResponse;

/*JWT tabanlı, oturumsuz (stateless) güvenlik ayarları.
Token'daki "rol" claim'i ROLE_<rol> yetkisine çevrilir; hasRole("YONETICI") gibi kontroller bununla çalışır.

Yetki iki katmanlı: aşağıdaki URL kuralları + rol gerektiren her controller'da @PreAuthorize (@EnableMethodSecurity).
Kaynak bazlı kurallar (kendi bileti, kendi şubesi, yetki seviyesi) servislerde kontrol edilir.
401/403 yanıtları da diğer hatalar gibi { "mesaj": "..." } biçiminde döner.*/
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final AuthenticationEntryPoint GIRIS_GEREKLI = (istek, yanit, hata) ->
            jsonHata(yanit, HttpServletResponse.SC_UNAUTHORIZED, "Oturum açmanız gerekiyor ya da oturumunuzun süresi doldu");

    private static final AccessDeniedHandler YETKI_YOK = (istek, yanit, hata) ->
            jsonHata(yanit, HttpServletResponse.SC_FORBIDDEN, "Bu işlem için yetkiniz yok");

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .cors(Customizer.withDefaults())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e.authenticationEntryPoint(GIRIS_GEREKLI).accessDeniedHandler(YETKI_YOK))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/error").permitAll()
                .requestMatchers("/api/auth/giris", "/api/auth/kayit").permitAll()
                // Sefer arama herkese açık (üye olmadan arama yapılabilir)
                .requestMatchers("/api/seferler/**").permitAll()
                .requestMatchers("/api/yonetici/**").hasRole("YONETICI")
                .requestMatchers("/api/gise/**").hasRole("GISE_GOREVLISI")
                .requestMatchers("/api/musteri/**").hasRole("MUSTERI")
                .anyRequest().authenticated())
            // Geçersiz/süresi dolmuş token da aynı 401 yanıtını alır
            .oauth2ResourceServer(oauth2 -> oauth2
                .authenticationEntryPoint(GIRIS_GEREKLI)
                .accessDeniedHandler(YETKI_YOK)
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    private static void jsonHata(HttpServletResponse yanit, int durum, String mesaj) throws IOException {
        yanit.setStatus(durum);
        yanit.setContentType("application/json");
        yanit.setCharacterEncoding(StandardCharsets.UTF_8.name());
        yanit.getWriter().write("{\"mesaj\":\"" + mesaj + "\"}");
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecretKey jwtAnahtari(@Value("${jwt.secret}") String secret) {
        byte[] anahtar = secret.getBytes(StandardCharsets.UTF_8);
        if (anahtar.length < 32) {
            throw new IllegalStateException("JWT_SECRET en az 32 karakter olmalı");
        }
        return new SecretKeySpec(anahtar, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey jwtAnahtari) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtAnahtari));
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey jwtAnahtari) {
        return NimbusJwtDecoder.withSecretKey(jwtAnahtari).macAlgorithm(MacAlgorithm.HS256).build();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter yetkiler = new JwtGrantedAuthoritiesConverter();
        yetkiler.setAuthoritiesClaimName("rol");
        yetkiler.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(yetkiler);
        return converter;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${cors.izinli-adresler}") List<String> izinliAdresler) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(izinliAdresler);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
