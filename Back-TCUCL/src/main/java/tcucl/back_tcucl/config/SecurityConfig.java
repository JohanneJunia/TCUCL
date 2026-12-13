package tcucl.back_tcucl.config;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.Customizer;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import static tcucl.back_tcucl.controller.ControllerConstante.*;

import tcucl.back_tcucl.filter.JwtFilter;
import tcucl.back_tcucl.service.impl.CustomUserDetailsServiceImpl;

@EnableMethodSecurity
@EnableWebSecurity
@Configuration
public class SecurityConfig {

    private final CustomUserDetailsServiceImpl customUserDetailsService;
    private final JwtUtils jwtUtils;
    private final JwtFilter jwtFilter;

    @Value("${app.cors.allowed-origin:${FRONT_ORIGIN:http://localhost:4200}}")
    private String corsAllowedOrigin;

    @Value("${app.dev-mode:false}")
    private boolean devMode;

    public SecurityConfig(CustomUserDetailsServiceImpl customUserDetailsService, JwtUtils jwtUtils, JwtFilter jwtFilter) {
        this.customUserDetailsService = customUserDetailsService;
        this.jwtUtils = jwtUtils;
        this.jwtFilter = jwtFilter;
    }

    @Bean
    public AuthenticationManager authenticationManager(HttpSecurity http, PasswordEncoder passwordEncoder) throws Exception {
        AuthenticationManagerBuilder authenticationManagerBuilder = http.getSharedObject(AuthenticationManagerBuilder.class);
        authenticationManagerBuilder.userDetailsService(customUserDetailsService).passwordEncoder(passwordEncoder);
        return authenticationManagerBuilder.build();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        // CORS TOUJOURS ACTIVÉ
        http.cors(Customizer.withDefaults());

        http

            .csrf(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> {
                var routes = auth
                    // OPTIONS = toujours autorisé (preflight CORS)
                    .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                    // Endpoints publics
                    .requestMatchers(
                            REST_API + REST_AUTH + REST_CONNEXION,
                            REST_API + REST_AUTH + REST_CHANGE_MDP_PREMIERE_CONNEXION,
                            REST_API + REST_AUTH + REST_FORGOT_PASSWORD,
                            REST_API + REST_AUTH + REST_RESET_PASSWORD
                    ).permitAll();
                var diagnostic = routes.requestMatchers(REST_API + "/test", REST_API + "/test/**",
                        "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml");
                if (devMode) diagnostic.permitAll();
                else diagnostic.denyAll();
                routes.anyRequest().authenticated();
            })
            .addFilterBefore(jwtFilter,
                             UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        // Origines autorisées depuis la propriété (séparées par des virgules si besoin)
        List<String> origins = Arrays.stream(corsAllowedOrigin.split(","))
            .map(String::trim)
            .map(s -> s.endsWith("/") ? s.substring(0, s.length() - 1) : s)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toList());

        // Toujours garder localhost/127.0.0.1 accessible pour les tests et le dev
        if (devMode && !origins.contains("http://localhost:4200")) {
            origins.add("http://localhost:[*]");
            origins.add("http://127.0.0.1:[*]");
        }

        // Utiliser setAllowedOriginPatterns (compatible avec allowCredentials et avec '*')
        configuration.setAllowedOriginPatterns(origins);

        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.addAllowedHeader("*");
        configuration.setExposedHeaders(Arrays.asList("Authorization", "Content-Type", "Content-Disposition", "Retry-After",
                tcucl.back_tcucl.service.impl.FacteursManquantsRequete.ENTETE,
                tcucl.back_tcucl.service.impl.FacteursManquantsRequete.ENTETE_DETAIL));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);

        return source;
    }
}