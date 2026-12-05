package com.commerce.identity.security;

import com.commerce.identity.common.metrics.AuthMetrics;
import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;
import com.commerce.identity.security.jwt.JwtService;
import com.commerce.identity.user.UserEntity;
import com.commerce.identity.user.UserMapper;
import com.commerce.identity.user.dto.response.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService{
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final AuthMetrics authMetrics;
    @Override
    @Transactional
    public LoginResponse login(LoginRequest request) {

        try {
            Authentication authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.email() , request.password())
            );

            CustomUserDetails user = (CustomUserDetails) authentication.getPrincipal();



            String accessToken = jwtService.issueToken(user);
            authMetrics.incrementLoginSuccess();
            return userMapper.toLoginResponse(accessToken , user.getUser());
        } catch (AuthenticationException e) {
            authMetrics.incrementLoginFailure();    // ← ADD
            throw e;    // re-throw so GlobalExceptionHandler handles response , for this we have added AuthenticationException.class in GlobalExceptionHandler , because it was showing Internal Server Error so we handled AuthenticationException in GEH
        }

    }


}
