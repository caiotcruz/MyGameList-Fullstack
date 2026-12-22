package com.caiotcruz.mygamelist.infra.security;

import com.caiotcruz.mygamelist.service.AuthorizationService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Component
public class SecurityFilter extends OncePerRequestFilter {

    private static final Logger logger = LoggerFactory.getLogger(SecurityFilter.class);

    private final TokenService tokenService;
    private final SecurityEvents events;
    private final AuthorizationService authorizationService;

    public SecurityFilter(TokenService tokenService, 
                          AuthorizationService authorizationService, SecurityEvents events) {
        this.events=events;
        this.tokenService = tokenService;
        this.authorizationService = authorizationService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = recoverToken(request);

        if (token != null) {
            try {
                String login = tokenService.validateToken(token);

                if (login != null && !login.isBlank()) {
                    UserDetails user = authorizationService.loadUserByUsername(login);

                    if (user instanceof com.caiotcruz.mygamelist.model.User account
                            && account.isEnabled() && !account.isRestricted() && tokenService.matchesVersion(token, account)) {
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
                        
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    } else { events.record("token_rejected"); }
                } else { events.record("token_invalid"); }
            } catch (Exception e) {
                if(!(e instanceof org.springframework.security.core.userdetails.UsernameNotFoundException)) {
                    SecurityResponses.reject(response,new SecurityRejection(503,"AUTH_UNAVAILABLE","Autenticação temporariamente indisponível.",30));
                    return;
                }
                SecurityContextHolder.clearContext();
            }
        }

        filterChain.doFilter(request, response);
    }

    private String recoverToken(HttpServletRequest request) {
    String authHeader = request.getHeader("Authorization");
    if (authHeader == null || !authHeader.startsWith("Bearer ")) {
        return null;
    }
    return authHeader.substring(7);
}

}