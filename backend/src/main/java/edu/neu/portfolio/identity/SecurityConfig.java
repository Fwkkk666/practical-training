package edu.neu.portfolio.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import edu.neu.portfolio.http.ApiError;
import edu.neu.portfolio.http.ApiReply;

@Configuration
class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectMapper json) throws Exception {
        return http
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .authorizeHttpRequests(access -> access
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/health").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, error) -> write(json, req, res, ApiError.UNAUTHENTICATED))
                        .accessDeniedHandler((req, res, error) -> write(json, req, res, ApiError.FORBIDDEN)))
                .build();
    }

    private void write(ObjectMapper json, HttpServletRequest request, HttpServletResponse response,
                       ApiError error) throws IOException {
        response.setStatus(error.status());
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), ApiReply.error(request, error));
    }
}
