package com.dbu.maintenance.server.security;
import com.dbu.maintenance.server.persistence.UserRepository;
import org.springframework.context.annotation.*;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
@Configuration @EnableMethodSecurity
public class SecurityConfig {
 @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
 @Bean UserDetailsService userDetailsService(UserRepository users){return username->users.findByUsername(username).filter(u->u.active).map(u->User.withUsername(u.username).password(u.passwordHash).roles(u.role.name()).build()).orElseThrow(()->new UsernameNotFoundException("Account not found"));}
 @Bean SecurityFilterChain filterChain(HttpSecurity http)throws Exception{return http.csrf(c->c.disable()).authorizeHttpRequests(a->a.requestMatchers("/api/auth/register","/api/auth/password-reset/request","/api/auth/password-reset/confirm","/api/health").permitAll().anyRequest().authenticated()).httpBasic(Customizer.withDefaults()).build();}
}
