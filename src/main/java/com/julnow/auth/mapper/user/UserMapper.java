package com.julnow.auth.mapper.user;

import java.time.Instant;
import java.util.Optional;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;

// SQL is in resources/mybatis/user/UserMapper.xml
@Mapper
public interface UserMapper {

    // Username and email ignore case. The admin role and its permissions come with the user
    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    Optional<User> findById(Long id);

    // The row stays locked until the transaction ends. Without the admin role
    Optional<User> findByIdForUpdate(Long id);

    boolean existsByRole(Role role);

    // The phone is saved as +855...
    Optional<User> findByPhone(String phone);

    // Sets user.id from the database
    void insert(User user);

    // New register over an account that was never verified
    void replaceUnverified(@Param("id") Long id, @Param("fullName") String fullName, @Param("phone") String phone,
                           @Param("passwordHash") String passwordHash);

    void clearPhone(Long id);

    void markEmailVerified(Long id);

    void updateRole(@Param("id") Long id, @Param("role") Role role);

    void updateStatus(@Param("id") Long id, @Param("status") UserStatus status);

    void updateLastLogin(@Param("id") Long id, @Param("lastLoginAt") Instant lastLoginAt);

    // Usernames can't contain "@", so a login with "@" is always an email
    default Optional<User> findByLogin(String login) {
        return login.contains("@") ? findByEmail(login) : findByUsername(login);
    }
}
