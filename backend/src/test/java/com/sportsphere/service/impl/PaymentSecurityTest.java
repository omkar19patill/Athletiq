package com.sportsphere.service.impl;

import com.sportsphere.dto.request.auth.RegisterRequest;
import com.sportsphere.entity.Booking;
import com.sportsphere.entity.User;
import com.sportsphere.entity.enums.BookingStatus;
import com.sportsphere.entity.enums.PaymentStatus;
import com.sportsphere.entity.enums.Role;
import com.sportsphere.exception.BusinessException;
import com.sportsphere.repository.BookingRepository;
import com.sportsphere.repository.RefreshTokenRepository;
import com.sportsphere.repository.SlotRepository;
import com.sportsphere.repository.UserRepository;
import com.sportsphere.security.jwt.JwtTokenProvider;
import com.stripe.net.Webhook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Sign-up cannot grant ADMIN; payments cannot be confirmed by strangers or forged webhooks. */
class PaymentSecurityTest {

    private final BookingRepository bookings = mock(BookingRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PaymentServiceImpl payments =
            new PaymentServiceImpl(bookings, mock(SlotRepository.class), users);

    private final User owner = User.builder().id(1L).email("a@x.com").role(Role.CUSTOMER).build();
    private final User stranger = User.builder().id(2L).email("b@x.com").role(Role.CUSTOMER).build();
    private final Booking booking = Booking.builder().bookingNumber("BK1").customer(owner)
            .bookingStatus(BookingStatus.PENDING).paymentStatus(PaymentStatus.PENDING).build();

    @BeforeEach
    void setUp() {
        when(bookings.findByBookingNumber("BK1")).thenReturn(Optional.of(booking));
        when(users.findByEmail("a@x.com")).thenReturn(Optional.of(owner));
        when(users.findByEmail("b@x.com")).thenReturn(Optional.of(stranger));
    }

    @Test
    void strangerCannotConfirmSomeoneElsesPayment() {
        assertThrows(AccessDeniedException.class, () -> payments.confirmPayment("b@x.com", "BK1"));
        verify(bookings, never()).save(any());
    }

    @Test
    void cancelledBookingCannotBecomePaid() {
        booking.setBookingStatus(BookingStatus.CANCELLED);
        assertThrows(BusinessException.class, () -> payments.confirmPayment("a@x.com", "BK1"));
        verify(bookings, never()).save(any());
    }

    @Test
    void webhookIsRejectedWithoutSigningSecret() {
        ReflectionTestUtils.setField(payments, "stripeWebhookSecret", "whsec_mock_webhook_secret");
        String forged = "{\"type\":\"payment_intent.succeeded\",\"data\":{\"object\":{\"metadata\":{\"bookingNumber\":\"BK1\"}}}}";
        assertThrows(BusinessException.class, () -> payments.handleWebhook(forged, null));
        verify(bookings, never()).save(any());
    }

    @Test
    void webhookRequiresAValidSignature() throws Exception {
        String secret = "whsec_unit_test_only";
        ReflectionTestUtils.setField(payments, "stripeWebhookSecret", secret);
        String payload = "{\"id\":\"evt_1\",\"object\":\"event\",\"type\":\"customer.created\",\"data\":{\"object\":{}}}";
        long now = System.currentTimeMillis() / 1000;

        assertThrows(BusinessException.class, () -> payments.handleWebhook(payload, null));
        assertThrows(BusinessException.class, () -> payments.handleWebhook(payload, "t=" + now + ",v1=forged"));

        // Control: a correctly signed request is accepted, so the rejections above are about the signature
        String signature = Webhook.Util.computeHmacSha256(secret, now + "." + payload);
        assertDoesNotThrow(() -> payments.handleWebhook(payload, "t=" + now + ",v1=" + signature));
    }

    @Test
    void ownerAndAdminCanConfirmPayment() {
        // Stop at save: building the full response needs venue data that is irrelevant here
        when(bookings.save(any())).thenThrow(new IllegalStateException("reached save"));
        User admin = User.builder().id(3L).email("admin@x.com").role(Role.ADMIN).build();
        when(users.findByEmail("admin@x.com")).thenReturn(Optional.of(admin));

        for (String email : new String[]{"a@x.com", "admin@x.com"}) {
            booking.setPaymentStatus(PaymentStatus.PENDING);
            assertThrows(IllegalStateException.class, () -> payments.confirmPayment(email, "BK1"));
            assertEquals(PaymentStatus.PAID, booking.getPaymentStatus());
        }
    }

    @Test
    void publicSignUpAlwaysCreatesCustomer() {
        RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
        when(tokens.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(users.save(any())).thenAnswer(inv -> inv.getArgument(0));
        AuthServiceImpl auth = new AuthServiceImpl(users, tokens, mock(PasswordEncoder.class),
                mock(AuthenticationManager.class), mock(JwtTokenProvider.class));
        ReflectionTestUtils.setField(auth, "refreshTokenExpiration", 60_000L);

        assertEquals(Role.CUSTOMER, auth.register(new RegisterRequest()).getRole());
    }
}
