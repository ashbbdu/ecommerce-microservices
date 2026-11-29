package com.commerce.identity.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration  // @Configuration — marks a class as a source of bean definitions, usually through @Bean methods.
public class PasswordEncoderConfig {
    @Bean
    public PasswordEncoder passwordEncoder () {
       return new BCryptPasswordEncoder();
    }
}
