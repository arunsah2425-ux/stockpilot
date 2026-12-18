package com.stockpilot.config;

import com.stockpilot.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Authentication (who are you?) + Authorization (what may you do?).
 * - Login checks email + BCrypt-hashed password from the users table.
 * - OWNER can do everything. STAFF cannot see profit reports or delete.
 * - The browser keeps a session cookie after login.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        // BCrypt: one-way hash. Even we cannot read the original password back.
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService(UserRepository users) {
        return email -> users.findByEmail(email)
                .map(u -> User.withUsername(u.getEmail())
                        .password(u.getPassword())
                        .roles(u.getRole().name()) // OWNER or STAFF
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            // CSRF is disabled to keep this student project simple with fetch() calls.
            // For a public production app, enable CSRF protection.
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                    .requestMatchers("/", "/index.html", "/offline.html", "/manifest.webmanifest", "/sw.js", "/icons/**", "/css/**", "/js/**", "/favicon.ico").permitAll()
                    .requestMatchers("/api/reports/**").hasRole("OWNER")          // profit = owner only
                    .requestMatchers("/api/users/me/photo").authenticated()       // own profile photo: Owner + Staff
                    .requestMatchers("/api/users/**").hasRole("OWNER")            // staff accounts = owner only
                    .requestMatchers(HttpMethod.DELETE, "/api/products/**").hasRole("OWNER")
                    .requestMatchers(HttpMethod.DELETE, "/api/customers/**").hasRole("OWNER")
                    .requestMatchers("/api/**").authenticated()
                    .anyRequest().authenticated())
            .formLogin(form -> form
                    .loginProcessingUrl("/api/login")       // JavaScript posts email+password here
                    .usernameParameter("email")
                    .successHandler((req, res, auth) -> writeJson(res, 200, "{\"ok\":true}"))
                    .failureHandler((req, res, ex) -> writeJson(res, 401,
                            "{\"error\":\"Wrong email or password\"}")))
            .logout(logout -> logout
                    .logoutUrl("/api/logout")
                    .logoutSuccessHandler((req, res, auth) -> writeJson(res, 200, "{\"ok\":true}")))
            .exceptionHandling(ex -> ex
                    .authenticationEntryPoint((req, res, e) -> {
                        // API calls get JSON; page visits go to the login page.
                        if (req.getRequestURI().startsWith("/api/")) {
                            writeJson(res, 401, "{\"error\":\"Please login first\"}");
                        } else {
                            res.sendRedirect("/");
                        }
                    })
                    .accessDeniedHandler((req, res, e) ->
                            writeJson(res, 403, "{\"error\":\"Only the Owner can do this\"}")));
        return http.build();
    }

    private void writeJson(HttpServletResponse res, int status, String body) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write(body);
    }
}
