package com.commerce.identity.security;

import com.commerce.identity.common.exception.ResourceNotFoundException;
import com.commerce.identity.refresh.InvalidRefreshTokenException;
import com.commerce.identity.refresh.RefreshTokenService;
import com.commerce.identity.refresh.dto.request.RefreshRequest;
import com.commerce.identity.refresh.dto.response.RefreshResponse;
import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;
import com.commerce.identity.security.jwt.JwtService;
import com.commerce.identity.user.UserEntity;
import com.commerce.identity.user.UserMapper;
import com.commerce.identity.user.UserRepository;
import com.commerce.identity.user.UserService;
import com.commerce.identity.user.dto.response.UserResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService{
    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    @Override
    public LoginResponse login(LoginRequest request) {
//        UserEntity user = userRepository.findByEmail(request.email()).orElseThrow(() ->
//                    new UsernameNotFoundException("Invalid Username or Password")
//                );

//        if(!passwordEncoder.matches(request.password() , user.getPasswordHash())) {
//            throw new BadCredentialsException("Invalid Username or password"); this thing will be done by Authentication block
//        }

//        if(!user.isEnabled()) {
//            throw new DisabledException("User not enabled please contact Admin !");
//        }

//        this will handle all the Authentication Errors we need not to handle it manually
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.email() , request.password())
        );


//        System.out.println(authentication.getAuthorities() + " Authorities");

        CustomUserDetails user = (CustomUserDetails) authentication.getPrincipal();
        String token = jwtService.issueToken(user);
        log.info("User login completed with email : {} " , request.email());

        String refreshToken = refreshTokenService.issueFor(user.getUser().getId());
        log.info("User refresh token created for user  : {} " , request.email());
        return userMapper.toLoginResponse(token ,refreshToken , user.getUser());
    }

    @Override
    @Transactional
    public RefreshResponse refreshToken(RefreshRequest request) {

        RefreshTokenService.RotationResult res = refreshTokenService.validateAndRotate(request.refreshToken());

        UserEntity user = userRepository.findById(res.userId()).orElseThrow(() ->
                       new  InvalidRefreshTokenException("Invalid Refresh Token")
                );

        if(!user.isEnabled()) {
            throw new InvalidRefreshTokenException("User account is disabled");
        }

        CustomUserDetails userDetails = new CustomUserDetails(user);
        String token = jwtService.issueToken(userDetails);
        return new RefreshResponse(token , res.newRefreshToken());
    }


}
