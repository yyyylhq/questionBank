package com.questionbank.user.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

import com.questionbank.security.JwtProperties;
import com.questionbank.user.dto.IamDtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@Profile("!test-offline")
public class IamAuthenticationService {

    private static final Duration TOKEN_LIFETIME = Duration.ofMinutes(15);
    private static final Logger LOG = LoggerFactory.getLogger(IamAuthenticationService.class);

    private final AuthenticationManager authenticationManager;
    private final IamUserService users;
    private final ObjectProvider<JwtEncoder> encoder;
    private final JwtProperties jwtProperties;

    public IamAuthenticationService(AuthenticationManager authenticationManager, IamUserService users,
                                    ObjectProvider<JwtEncoder> encoder, JwtProperties jwtProperties) {
        this.authenticationManager = authenticationManager;
        this.users = users;
        this.encoder = encoder;
        this.jwtProperties = jwtProperties;
    }

    public IamDtos.LoginResult login(IamDtos.Login request) {
        if (!IamUserService.fitsBcrypt(request.password())) {
            LOG.info("IAM operation=login outcome=rejected");
            throw new BadCredentialsException("Invalid credentials");
        }
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        } catch (AuthenticationException exception) {
            LOG.info("IAM operation=login outcome=rejected");
            throw exception;
        }
        var account = (LoginPrincipal) authentication.getPrincipal();
        var profile = users.activeProfile(account.userId());
        var signer = encoder.getIfAvailable();
        if (signer == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "JWT signing is unavailable");
        }
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(Long.toString(account.userId()))
                .issuer(jwtProperties.issuer())
                .audience(List.of(jwtProperties.audience()))
                .issuedAt(now)
                .expiresAt(now.plus(TOKEN_LIFETIME))
                .claim("roles", profile.roles().stream().map(IamDtos.RoleView::code).toList())
                .build();
        var token = signer.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        LOG.info("IAM operation=login outcome=success userId={}", account.userId());
        return new IamDtos.LoginResult(token, "Bearer", TOKEN_LIFETIME.toSeconds(), profile);
    }

    public static List<SimpleGrantedAuthority> authorities(List<IamDtos.RoleView> roles) {
        return roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role.code())).toList();
    }

    public static final class LoginPrincipal extends User {

        private final long userId;

        public LoginPrincipal(long userId, String username, String passwordHash, boolean active,
                              Collection<? extends GrantedAuthority> authorities) {
            super(username, passwordHash, active, true, true, true, authorities);
            this.userId = userId;
        }

        public long userId() {
            return userId;
        }
    }
}
