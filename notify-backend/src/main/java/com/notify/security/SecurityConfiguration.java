package com.notify.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    @Value("${notify.security.hsts-max-age:0}")
    private long hstsMaxAge;

    private void httpsHeaders(HttpSecurity http) {
        http.headers(headers -> headers
                // Local TLS must not pin localhost or its subdomains in browsers.
                // Deployment can opt into a bounded max-age after validating TLS.
                .httpStrictTransportSecurity(hsts -> hsts
                        .maxAgeInSeconds(hstsMaxAge).includeSubDomains(false).preload(false))
                .referrerPolicy(policy -> policy.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)));
    }

    @Bean
    @Order(1)
    SecurityFilterChain apiSecurity(HttpSecurity http, ObjectProvider<DevUser> devUser,
                                    ObjectProvider<JwtDecoder> auth0Decoder,
                                    @Value("${notify.auth0.roles-claim:https://notify.local/roles}") String rolesClaim) {
        httpsHeaders(http);
        http.securityMatcher("/api/**")
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/status", "/api/public/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/clients/register").permitAll()
                        // NTF-57: Notify's own sign-in page sends the credentials here.
                        .requestMatchers(HttpMethod.POST, "/api/auth/sign-in").permitAll()
                        .requestMatchers("/api/clients/me", "/api/clients/me/**").hasRole(Role.CLIENT.name())
                        .requestMatchers(HttpMethod.POST, "/api/support-tickets").hasRole(Role.CLIENT.name())
                        // NTF-43: managers list, read, answer and close tickets.
                        .requestMatchers(HttpMethod.GET, "/api/support-tickets", "/api/support-tickets/*")
                        .hasRole(Role.MANAGER.name())
                        .requestMatchers(HttpMethod.POST, "/api/support-tickets/*/replies", "/api/support-tickets/*/close")
                        .hasRole(Role.MANAGER.name())
                        .requestMatchers(HttpMethod.GET, "/api/workload").hasRole(Role.MANAGER.name())
                        .requestMatchers("/api/reports/**").hasAnyRole(Role.EMPLOYEE.name(), Role.MANAGER.name())
                        .requestMatchers("/api/matches/*", "/api/matches/*/decision")
                        .hasAnyRole(Role.EMPLOYEE.name(), Role.MANAGER.name())
                        .requestMatchers(HttpMethod.GET, "/api/investigations/*/evidence",
                                "/api/investigations/*/history")
                        .hasAnyRole(Role.EMPLOYEE.name(), Role.MANAGER.name())
                        .requestMatchers(HttpMethod.POST, "/api/investigations/*/evidence")
                        .hasAnyRole(Role.EMPLOYEE.name(), Role.MANAGER.name())
                        .requestMatchers("/api/accounts", "/api/accounts/**",
                                "/api/transfers", "/api/transfers/**",
                                "/api/transfer-destinations", "/api/transfer-destinations/**",
                                "/api/sources", "/api/sources/**",
                                "/api/collection-runs", "/api/collection-runs/**",
                                "/api/activity-log")
                        .hasRole(Role.MANAGER.name())
                        .requestMatchers("/api/me").authenticated()
                        .anyRequest().hasAnyRole(Role.EMPLOYEE.name(), Role.MANAGER.name()))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable);

        // NTF-4: clients sign in with Auth0 and call the API with an Auth0 access token (JWT).
        // The role comes from the token's roles claim; without one the user is a CLIENT.
        // The issuer and audience come from spring.security.oauth2.resourceserver.jwt.*.
        JwtDecoder decoder = auth0Decoder.getIfAvailable();
        if (decoder != null) {
            http.oauth2ResourceServer(resourceServer -> resourceServer
                    .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                    .jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(auth0Converter(rolesClaim))));
        }
        devUser.ifAvailable(user -> http.addFilterBefore(new DevUserFilter(user), AnonymousAuthenticationFilter.class));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain publicUiSecurity(HttpSecurity http) {
        httpsHeaders(http);
        return http.authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .build();
    }

    private static JwtAuthenticationConverter auth0Converter(String rolesClaim) {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new Auth0RolesConverter(rolesClaim));
        return converter;
    }

    // Prevent Boot from creating its default "user" account and generated password.
    // NTF-21 can replace this with its real authentication provider.
    @Bean
    UserDetailsService noPasswordUsers() {
        return username -> {
            throw new UsernameNotFoundException(username);
        };
    }
}
