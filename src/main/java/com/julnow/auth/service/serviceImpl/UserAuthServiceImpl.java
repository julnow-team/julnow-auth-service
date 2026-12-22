package com.julnow.auth.service.serviceImpl;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.common.PhoneNumbers;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.auth.register.RegisterRequest;
import com.julnow.auth.model.dto.response.auth.user.UserResponse;
import com.julnow.auth.model.user.User;
import com.julnow.auth.service.service.UserAuthService;

@Service
public class UserAuthServiceImpl implements UserAuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public UserAuthServiceImpl(UserMapper userMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    // No transaction: there is one insert, and the check after a duplicate needs a new one
    @Override
    public UserResponse register(RegisterRequest request) {
        // @Size counts characters, BCrypt counts bytes
        if (request.password().getBytes(StandardCharsets.UTF_8).length > AdminAuthServiceImpl.MAX_PASSWORD_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "password: is too long");
        }

        String email = request.email().toLowerCase(Locale.ROOT);
        String phone = request.phone() == null ? null : PhoneNumbers.normalize(request.phone());
        if (userMapper.existsByEmail(email)) {
            throw emailTaken();
        }
        if (phone != null && userMapper.existsByPhone(phone)) {
            throw duplicate(email);
        }

        User user = User.newTenant(request.fullName(), email, phone, passwordEncoder.encode(request.password()));
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // Another request took it after the checks above
            throw duplicate(email);
        }
        return UserResponse.from(user);
    }

    // Looks at the email again, another request may have just taken both. The email goes first
    private ApiException duplicate(String email) {
        return userMapper.existsByEmail(email) ? emailTaken() : phoneTaken();
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "This email already has an account");
    }

    private static ApiException phoneTaken() {
        return new ApiException(HttpStatus.CONFLICT, "PHONE_TAKEN", "This phone number already has an account");
    }
}
