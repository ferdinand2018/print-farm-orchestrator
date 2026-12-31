package io.printfarm.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http,

                                    @Value("${app.security.enabled}") boolean enabled,

                                    @Value("${app.security.issuer}") String issuer) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        if (!enabled) {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll()).build();
        }
        return http.authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/**").hasAuthority("SCOPE_farm.read")
                        .requestMatchers("/api/v1/attempts/**").hasAuthority("SCOPE_farm.operate")
                        .requestMatchers("/api/v1/orders/**", "/api/v1/plans/**", "/ws/**").hasAuthority("SCOPE_farm.plan")
                        .anyRequest().hasAuthority("SCOPE_farm.admin"))
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.decoder(JwtDecoders.fromIssuerLocation(issuer))))
                .build();
    }
}
