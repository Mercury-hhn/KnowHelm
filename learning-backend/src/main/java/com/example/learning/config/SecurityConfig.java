package com.example.learning.config;

import com.example.learning.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.Customizer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 安全配置：设置放行接口、JWT 过滤器等。
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final MaintenanceModeFilter maintenanceModeFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter, MaintenanceModeFilter maintenanceModeFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.maintenanceModeFilter = maintenanceModeFilter;
    }

    @org.springframework.beans.factory.annotation.Value("${app.swagger.public-enabled:false}")
    private boolean swaggerPublicEnabled;

    /**
     * 配置安全过滤链。
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> {
                auth.requestMatchers(HttpMethod.POST,
                    "/api/auth/otp/send",
                    "/api/auth/otp/login",
                    "/api/auth/password/login",
                    "/api/auth/password/forgot",
                    "/api/auth/password/reset",
                    "/api/auth/token/refresh",
                    "/api/auth/logout"
                ).permitAll()
                // WebSocket/SockJS 握手与回退端点需放行，实际鉴权在 STOMP CONNECT/SUBSCRIBE 阶段完成
                .requestMatchers("/ws", "/ws/**").permitAll()
                .requestMatchers("/actuator/health", "/actuator/info").permitAll();
                if (swaggerPublicEnabled) {
                    auth.requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll();
                } else {
                    auth.requestMatchers("/swagger-ui/**", "/v3/api-docs/**").hasAuthority("ADMIN");
                }
                auth.requestMatchers(HttpMethod.GET, "/").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/courses", "/api/courses/**").permitAll()
                    .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                    .anyRequest().authenticated();
            })
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        http.addFilterAfter(maintenanceModeFilter, JwtAuthenticationFilter.class);
        return http.build();
    }

    /**
     * 提供 AuthenticationManager 供认证流程使用。
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
