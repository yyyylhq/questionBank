package com.questionbank.security;

import java.util.List;

import com.questionbank.user.service.IamAuthenticationService.LoginPrincipal;
import com.questionbank.user.service.IamUserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration(proxyBeanMethods = false)
@Profile("!test-offline")
public class PasswordAuthenticationConfiguration {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(IamUserService users, PasswordEncoder passwords) {
        var provider = new DaoAuthenticationProvider(username -> {
            var user = users.findByUsername(username);
            if (user == null) {
                throw new UsernameNotFoundException("Account is unavailable");
            }
            // Authorities are loaded after authentication and on each bearer request.
            return new LoginPrincipal(user.getId(), user.getUsername(), user.getPasswordHash(),
                    Boolean.TRUE.equals(user.getIsActive()), List.of());
        });
        provider.setPasswordEncoder(passwords);
        return new ProviderManager(provider);
    }
}
