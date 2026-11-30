package com.julnow.auth.user;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    // lower() on both sides so the unique indexes on lower(username) and lower(email) are used
    @Query("select u from User u left join fetch u.adminRole where lower(u.username) = lower(:username)")
    Optional<User> findByUsernameLower(@Param("username") String username);

    @Query("select u from User u left join fetch u.adminRole where lower(u.email) = lower(:email)")
    Optional<User> findByEmailLower(@Param("email") String email);

    boolean existsByRole(Role role);

    // Usernames can't contain "@", so a login with "@" is always an email
    default Optional<User> findByLogin(String login) {
        return login.contains("@") ? findByEmailLower(login) : findByUsernameLower(login);
    }
}
