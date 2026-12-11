package com.nexus.datalake.payment.api;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.nexus.datalake.common.autoconfigure.NexusCommonAutoConfiguration;
import com.nexus.datalake.payment.config.SecurityConfig;
import com.nexus.datalake.payment.domain.Payment;
import com.nexus.datalake.payment.domain.PaymentMethod;
import com.nexus.datalake.payment.service.PaymentService;
import com.nexus.datalake.payment.service.PaymentStateException;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PaymentController.class, properties = {
        "nexus.security.api-keys.simulator=" + PaymentControllerTest.SIMULATOR_KEY,
        "nexus.security.api-keys.extractor=" + PaymentControllerTest.EXTRACTOR_KEY })
@Import(SecurityConfig.class)
@ImportAutoConfiguration(NexusCommonAutoConfiguration.class)
class PaymentControllerTest {

    static final String SIMULATOR_KEY = "test-simulator-key";

    static final String EXTRACTOR_KEY = "test-extractor-key";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService service;

    @Test
    void billReturns201() throws Exception {
        when(this.service.bill(7L, 42L, new BigDecimal("99.90"), LocalDate.of(2027, 1, 1))).thenReturn(payment());

        this.mockMvc.perform(withKey(post("/v1/payments"), SIMULATOR_KEY).content("""
                {"policyId": 7, "customerId": 42, "amount": 99.90, "dueDate": "2027-01-01"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/v1/payments/3"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void billRejectsNonPositiveAmountAndMissingFields() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/payments"), SIMULATOR_KEY).content("""
                {"amount": -5}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").exists())
                .andExpect(jsonPath("$.errors.policyId").exists())
                .andExpect(jsonPath("$.errors.customerId").exists())
                .andExpect(jsonPath("$.errors.dueDate").exists());
        verifyNoInteractions(this.service);
    }

    @Test
    void completeNeedsAMethod() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/payments/3/complete"), SIMULATOR_KEY).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.method").exists());

        when(this.service.complete(3L, PaymentMethod.CARD)).thenReturn(payment());
        this.mockMvc.perform(withKey(post("/v1/payments/3/complete"), SIMULATOR_KEY).content("""
                {"method": "CARD"}"""))
                .andExpect(status().isOk());
        verify(this.service).complete(3L, PaymentMethod.CARD);
    }

    @Test
    void completingTwiceIs409() throws Exception {
        when(this.service.complete(anyLong(), any())).thenThrow(
                new PaymentStateException("Payment 3 cannot move from COMPLETED to COMPLETED"));

        this.mockMvc.perform(withKey(post("/v1/payments/3/complete"), SIMULATOR_KEY).content("""
                {"method": "CARD"}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Invalid payment state"));
    }

    @Test
    void failAndRefundEndpoints() throws Exception {
        when(this.service.fail(3L)).thenReturn(payment());
        when(this.service.refund(3L)).thenReturn(payment());

        this.mockMvc.perform(withKey(post("/v1/payments/3/fail"), SIMULATOR_KEY)).andExpect(status().isOk());
        this.mockMvc.perform(withKey(post("/v1/payments/3/refund"), SIMULATOR_KEY)).andExpect(status().isOk());
        verify(this.service).fail(3L);
        verify(this.service).refund(3L);
    }

    @Test
    void extractorKeyIs403AndNoKeyIs401() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/payments/3/fail"), EXTRACTOR_KEY)).andExpect(status().isForbidden());
        this.mockMvc.perform(post("/v1/payments/3/fail")).andExpect(status().isUnauthorized());
        verifyNoInteractions(this.service);
    }

    private static MockHttpServletRequestBuilder withKey(MockHttpServletRequestBuilder request, String key) {
        return request.header(HttpHeaders.AUTHORIZATION, "ApiKey " + key).contentType(MediaType.APPLICATION_JSON);
    }

    private static Payment payment() {
        Payment payment = new Payment(7L, 42L, new BigDecimal("99.90"), LocalDate.of(2027, 1, 1));
        ReflectionTestUtils.setField(payment, "paymentId", 3L);   // as if persisted
        return payment;
    }
}
