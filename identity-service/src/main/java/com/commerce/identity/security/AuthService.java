package com.commerce.identity.security;

import com.commerce.identity.refresh.dto.request.RefreshRequest;
import com.commerce.identity.refresh.dto.response.RefreshResponse;
import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;
import com.commerce.identity.user.dto.response.UserResponse;

public interface AuthService {
     LoginResponse login (LoginRequest request);
     RefreshResponse refreshToken (RefreshRequest request);
}
