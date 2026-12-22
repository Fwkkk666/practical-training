package edu.neu.portfolio.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.neu.portfolio.http.ApiError;
import edu.neu.portfolio.http.ApiReply;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseCookie;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

import static edu.neu.portfolio.identity.Permissions.*;

@Configuration
@EnableMethodSecurity
class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService users, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }

    @Bean
    SecurityContextRepository contexts() {
        return new DelegatingSecurityContextRepository(
                new RequestAttributeSecurityContextRepository(), new HttpSessionSecurityContextRepository());
    }

    @Bean
    CsrfTokenRepository csrfTokens() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    SessionAuthenticationStrategy loginSessionStrategy(CsrfTokenRepository csrfTokens) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrfTokens)));
    }

    @Bean
    WebSecurityCustomizer rejectedRequests(ObjectMapper json) {
        return web -> web.requestRejectedHandler((req, res, error) ->
                write(json, req, res, ApiError.BAD_REQUEST));
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, ObjectMapper json, SecurityContextRepository contexts,
                                 CsrfTokenRepository tokens,
                                 @Value("${server.servlet.session.cookie.name}") String cookieName,
                                 @Value("${server.servlet.session.cookie.secure}") boolean secure) throws Exception {
        var expiredCookie = ResponseCookie.from(cookieName, "")
                .path("/").httpOnly(true).sameSite("Lax").secure(secure).maxAge(0).build();
        return http
                .securityContext(context -> context.securityContextRepository(contexts))
                .csrf(csrf -> csrf.csrfTokenRepository(tokens))
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .addLogoutHandler((req, res, authentication) ->
                                res.addHeader(HttpHeaders.SET_COOKIE, expiredCookie.toString()))
                        .logoutSuccessHandler((req, res, authentication) ->
                                write(json, req, res, null)))
                .authorizeHttpRequests(access -> access
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/health", "/api/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers("/api/products", "/api/products/**").hasAuthority(PRODUCT_EDIT)
                        .requestMatchers("/api/portfolio", "/api/portfolio/**").hasAuthority(PORTFOLIO_EDIT)
                        .requestMatchers("/api/reviews", "/api/reviews/**").hasAnyAuthority(REVIEW_INITIAL, REVIEW_FINAL)
                        .requestMatchers("/api/market", "/api/market/**").hasAuthority(MARKET_READ)
                        .requestMatchers("/api/orders", "/api/orders/**").hasAuthority(ORDER_SELF)
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, error) -> write(json, req, res, ApiError.UNAUTHENTICATED))
                        .accessDeniedHandler((req, res, error) -> write(json, req, res,
                                error instanceof CsrfException ? ApiError.INVALID_CSRF : ApiError.FORBIDDEN)))
                .build();
    }

    private static void write(ObjectMapper json, HttpServletRequest request, HttpServletResponse response,
                              ApiError error) throws IOException {
        response.setStatus(error == null ? 200 : error.status());
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), error == null
                ? ApiReply.ok(request, null) : ApiReply.error(request, error));
    }
}
