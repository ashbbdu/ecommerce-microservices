package com.commerce.identity.user;

import com.commerce.identity.common.exception.ResourceAlreadyExistsException;
import com.commerce.identity.common.exception.ResourceAlreadyExistsException;
import com.commerce.identity.user.dto.request.CreateUserRequest;
import com.commerce.identity.user.dto.response.UserResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;


//- @ExtendWith(MockitoExtension.class) — tells JUnit 5: "use Mockito for this class." Enables @Mock and @InjectMocks to actually work. Without it, those annotations are inert and you get
//   nulls.
//  - @Mock — creates a fake object. userRepository is NOT a real repository; it's a Mockito-generated stand-in that returns default values (null, 0, false) until you teach it otherwise.
//  - @InjectMocks — creates UserServiceImpl with the mocked fields injected via its constructor. Mockito automatically figures out which @Mock matches which constructor parameter.
//

@ExtendWith(MockitoExtension.class)
public class UserServiceImplTest {
    @Mock
    private UserRepository userRepository;
    @Mock
    private UserMapper userMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @InjectMocks
    private UserServiceImpl userService;

    @Test
    public void register_shouldThrough_whenEmailAlreadyPresent () {
        CreateUserRequest request = new CreateUserRequest(
                "existing@example.com",
                "pass1234567",
                "Existing",
                "User"
        );

        when(userRepository.existsByEmail("existing@example.com")).thenReturn(true);

//        It better throw a ResourceAlreadyExistsException with a message containing 'existing@example.com'. If not, fail the test."
        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(ResourceAlreadyExistsException.class)
                .hasMessageContaining("existing@example.com");

//Why verify(never()) is critical even though service threw
//
//  Imagine a future dev accidentally reorders the service:
//
//  public UserResponse register(CreateUserRequest request) {
//      String hashed = passwordEncoder.encode(request.password());   // ← bug: happens FIRST now
//
//      if (userRepository.existsByEmail(request.email())) {
//          throw new ResourceAlreadyExistsException(...);
//      }
//      // ...
//  }
//
//  With the bug above:
//  - Service still throws the right exception for duplicate email ✓
//  - assertThatThrownBy passes ✓
//  - .isInstanceOf passes ✓
//  - .hasMessageContaining passes ✓
//  - BUT verify(passwordEncoder, never()).encode(any()) FAILS — encode WAS called before the throw.
//
//  The verify catches the EXACT bug that assertThatThrownBy would miss. It pins the invariant: "fail-fast — don't do expensive work (bcrypt) before checking the cheap thing (DB
//  existence)."
//
        verify(userRepository, never()).save(any());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    public void register_shouldReturnUserResponse_whenEmailIsUnique () {
        CreateUserRequest request = new CreateUserRequest(
                "newuser@example.com",
                "abcdef12",
                "Test",
                "User"
        );

        UserEntity entityToSave = mock(UserEntity.class);
        UserEntity savedEntity = mock(UserEntity.class);

        UserResponse expectedResponse = new UserResponse(42L ,
                "newuser@example.com" ,
                "Test" ,
                "User" ,
                Role.USER ,
                false ,
                Instant.now() ,
                Instant.now());

        when(userRepository.existsByEmail("newuser@example.com")).thenReturn(false);
        when(passwordEncoder.encode("abcdef12")).thenReturn("$1maksimn");
        when(userMapper.toEntity(request , "$1maksimn")).thenReturn(entityToSave);
        when(userRepository.save(entityToSave)).thenReturn(savedEntity);
        when(userMapper.toResponse(savedEntity)).thenReturn(expectedResponse);

//         What: finally, call the service for real.
        UserResponse actual = userService.register(request);

        assertThat(actual).isSameAs(expectedResponse);
        verify(userRepository).existsByEmail("newuser@example.com");
        verify(passwordEncoder).encode("abcdef12");
        verify(userRepository).save(entityToSave);


    }



}
