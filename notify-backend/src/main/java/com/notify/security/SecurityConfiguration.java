package com.notify.security;

import org.springframework.beans.factory.ObjectProvider;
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
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    @Bean
    @Order(1)
    SecurityFilterChain apiSecurity(HttpSecurity http, ObjectProvider<DevUser> devUser) throws Exception {
        http.securityMatcher("/api/**")
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/status", "/api/public/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/clients/register").permitAll()
                        .requestMatchers("/api/clients/me", "/api/clients/me/**").hasRole(Role.CLIENT.name())
                        .requestMatchers(HttpMethod.POST, "/api/support-tickets").hasRole(Role.CLIENT.name())
                        .requestMatchers(HttpMethod.GET, "/api/support-tickets").hasRole(Role.MANAGER.name())
                        .requestMatchers(HttpMethod.POST, "/api/support-tickets/*/replies")
                        .hasRole(Role.MANAGER.name())
                        .requestMatchers("/api/accounts", "/api/accounts/**",
                                "/api/transfers", "/api/transfers/**",
                                "/api/transfer-destinations", "/api/transfer-destinations/**",
                                "/api/sources", "/api/sources/**",
                                "/api/collection-runs", "/api/collection-runs/**",
                                "/api/activity-log", "/api/statistics/workload")
                        .hasRole(Role.MANAGER.name())
                        .requestMatchers("/api/me").authenticated()
                        .anyRequest().hasAnyRole(Role.EMPLOYEE.name(), Role.MANAGER.name()))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable);

        devUser.ifAvailable(user -> http.addFilterBefore(new DevUserFilter(user), AnonymousAuthenticationFilter.class));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain publicUiSecurity(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .build();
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
