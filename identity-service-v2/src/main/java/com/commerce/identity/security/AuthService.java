package com.commerce.identity.security;

import com.commerce.identity.security.dto.request.LoginRequest;
import com.commerce.identity.security.dto.response.LoginResponse;



public interface AuthService {
    LoginResponse login (LoginRequest request);
}
