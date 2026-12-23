package com.example.learning.auth;

import com.example.learning.AbstractIntegrationTest;
import com.example.learning.modules.user.entity.User;
import com.example.learning.modules.user.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies concurrent OTP provisioning reuses the row winning the unique email insert. */
class RegistrationPostgresConcurrencyIntegrationTest extends AbstractIntegrationTest {

    @Autowired private UserService userService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String email;
    private String phone;

    @AfterEach
    void cleanup() {
        if (email != null) {
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", email);
        }
        if (phone != null) {
            jdbcTemplate.update("DELETE FROM users WHERE phone = ?", phone);
        }
    }

    @Test
    void concurrentEmailProvisioningReturnsOneCommittedUser() throws Exception {
        email = "otp-race-" + UUID.randomUUID() + "@example.com";
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<User>> futures = List.of(
                pool.submit(() -> provision(email, ready, start)),
                pool.submit(() -> provision(email, ready, start))
            );
            ready.await();
            start.countDown();
            User first = futures.get(0).get();
            User second = futures.get(1).get();
            assertThat(first.getId()).isEqualTo(second.getId());
            assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentPhoneProvisioningReturnsOneCommittedUser() throws Exception {
        phone = "138" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<User>> futures = List.of(
                pool.submit(() -> provisionPhone(phone, ready, start)),
                pool.submit(() -> provisionPhone(phone, ready, start))
            );
            ready.await();
            start.countDown();
            assertThat(futures.get(0).get().getId()).isEqualTo(futures.get(1).get().getId());
            assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE phone = ?", Integer.class, phone)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private User provision(String value, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await();
        return userService.getOrCreate("email", value);
    }

    private User provisionPhone(String value, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await();
        return userService.getOrCreate("sms", value);
    }
}
