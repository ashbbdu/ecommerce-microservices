package com.commerce.identity.user;

import com.commerce.identity.common.exception.ResourceAlreadyExistsException;
import com.commerce.identity.common.exception.ResourceNotFoundException;
import com.commerce.identity.common.metrics.AuthMetrics;
import com.commerce.identity.security.CustomUserDetails;
import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final AuthMetrics authMetrics;
    @Override
    public UserResponse register(CreateUserRequest request) {
//        System.out.println(request.toString() + " requ data");
        if(userRepository.existsByEmail(request.email())) {
            throw new ResourceAlreadyExistsException("User with email : " + request.email() + " already exists !");
        }

        String hashedPassword = passwordEncoder.encode(request.password());
        UserEntity user = userMapper.toEntity(request , hashedPassword);

        UserEntity savedUser = userRepository.save(user);
        authMetrics.incrementUserRegistered();
        return userMapper.toResponse(savedUser);
    }


    @Override
    @Transactional
    public UserResponse approve(Long id) {
        UserEntity user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));
        user.setEnabled(true);
        return userMapper.toResponse(user);
    }

    @Override
    public UserResponse me(CustomUserDetails principal) {
        return userMapper.toResponse(principal.getUser());
    }

}
