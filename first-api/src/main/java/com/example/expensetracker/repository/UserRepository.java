package com.example.expensetracker.repository;

import com.example.expensetracker.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);

    @Modifying
    @Query(value = "UPDATE users SET summary_revision = summary_revision + 1 WHERE id = :userId", nativeQuery = true)
    int bumpSummaryRevision(@Param("userId") Long userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.passwordHash = :replacement where u.email = :email and u.passwordHash = :previous")
    int replacePasswordHash(@Param("email") String email, @Param("previous") String previous,
                            @Param("replacement") String replacement);
}
