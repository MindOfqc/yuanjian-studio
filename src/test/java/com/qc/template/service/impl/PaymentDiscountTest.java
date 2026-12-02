package com.qc.template.service.impl;

import com.qc.template.mapper.PaymentRecordMapper;
import com.qc.template.mapper.UserMapper;
import com.qc.template.model.entity.PaymentRecord;
import com.qc.template.model.entity.User;
import com.stripe.model.checkout.Session;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PaymentDiscountTest {
    @Test
    void unpaidCheckoutDoesNotGrantVip() {
        UserMapper users = mock(UserMapper.class);
        PaymentRecordMapper records = mock(PaymentRecordMapper.class);
        PaymentServiceImpl service = new PaymentServiceImpl(null, users, records, null);
        Session session = mock(Session.class);
        when(session.getPaymentStatus()).thenReturn("unpaid");
        service.handlePaymentSuccess(session);
        verifyNoInteractions(users, records);
    }

    @Test
    void paidCheckoutStoresActualDiscountedAmountAndGrantsVip() {
        UserMapper users = mock(UserMapper.class);
        PaymentRecordMapper records = mock(PaymentRecordMapper.class);
        PaymentServiceImpl service = new PaymentServiceImpl(null, users, records, null);
        Session session = mock(Session.class);
        when(session.getPaymentStatus()).thenReturn("paid");
        when(session.getId()).thenReturn("cs_test");
        when(session.getAmountTotal()).thenReturn(9900L);
        when(session.getPaymentIntent()).thenReturn("pi_test");
        when(records.selectOneByQuery(any())).thenReturn(PaymentRecord.builder().id(12L).userId(4L).status("PENDING").build());
        when(users.selectOneById(4L)).thenReturn(User.builder().id(4L).userRole("user").build());
        service.handlePaymentSuccess(session);
        ArgumentCaptor<PaymentRecord> saved = ArgumentCaptor.forClass(PaymentRecord.class);
        verify(records).update(saved.capture());
        assertEquals(new BigDecimal("99.00"), saved.getValue().getAmount());
        assertEquals("SUCCEEDED", saved.getValue().getStatus());
        verify(users).update(any(User.class));
    }
}
