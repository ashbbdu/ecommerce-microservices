package com.commerce.identity.user;

import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;

public interface UserService {
     UserResponse register (CreateUserRequest request);
}
