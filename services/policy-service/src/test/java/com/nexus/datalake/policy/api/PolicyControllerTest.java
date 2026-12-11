package com.nexus.datalake.policy.api;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.nexus.datalake.common.autoconfigure.NexusCommonAutoConfiguration;
import com.nexus.datalake.policy.config.SecurityConfig;
import com.nexus.datalake.policy.domain.BillingFrequency;
import com.nexus.datalake.policy.domain.Policy;
import com.nexus.datalake.policy.domain.PolicyType;
import com.nexus.datalake.policy.service.NewPolicy;
import com.nexus.datalake.policy.service.PolicyService;
import com.nexus.datalake.policy.service.PolicyStateException;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PolicyController.class, properties = {
        "nexus.security.api-keys.simulator=" + PolicyControllerTest.SIMULATOR_KEY,
        "nexus.security.api-keys.extractor=" + PolicyControllerTest.EXTRACTOR_KEY })
@Import(SecurityConfig.class)
@ImportAutoConfiguration(NexusCommonAutoConfiguration.class)
class PolicyControllerTest {

    static final String SIMULATOR_KEY = "test-simulator-key";

    static final String EXTRACTOR_KEY = "test-extractor-key";

    private static final String VALID_CREATE = """
            {"customerId": 42, "policyType": "HOME", "premiumAmount": 120.50, "billingFrequency": "MONTHLY",
             "startDate": "2027-01-01", "endDate": "2027-12-31"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PolicyService service;

    @Test
    void createReturns201() throws Exception {
        when(this.service.create(any(NewPolicy.class))).thenReturn(policy());

        this.mockMvc.perform(withKey(post("/v1/policies"), SIMULATOR_KEY).content(VALID_CREATE))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/v1/policies/7"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.premiumAmount").value(120.50));
        verify(this.service).create(new NewPolicy(42L, PolicyType.HOME, new BigDecimal("120.50"),
                BillingFrequency.MONTHLY, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31)));
    }

    @Test
    void createRejectsEndBeforeStartAndNonPositivePremium() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/policies"), SIMULATOR_KEY).content("""
                {"customerId": 42, "policyType": "HOME", "premiumAmount": 0, "billingFrequency": "MONTHLY",
                 "startDate": "2027-01-01", "endDate": "2026-12-31"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.premiumAmount").exists())
                .andExpect(jsonPath("$.errors.endDateOnOrAfterStartDate").value("endDate must be on or after startDate"));
        verifyNoInteractions(this.service);
    }

    @Test
    void createRejectsMissingFieldsAndMoreThanTwoDecimals() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/policies"), SIMULATOR_KEY).content("""
                {"premiumAmount": 10.505}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.customerId").exists())
                .andExpect(jsonPath("$.errors.policyType").exists())
                .andExpect(jsonPath("$.errors.premiumAmount").exists())
                .andExpect(jsonPath("$.errors.billingFrequency").exists())
                .andExpect(jsonPath("$.errors.startDate").exists())
                .andExpect(jsonPath("$.errors.endDate").exists());
    }

    @Test
    void unknownEnumValueIs400() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/policies"), SIMULATOR_KEY).content(
                VALID_CREATE.replace("\"HOME\"", "\"BOAT\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(this.service);
    }

    @Test
    void forbiddenTransitionIs409ProblemDetail() throws Exception {
        when(this.service.lapse(7L)).thenThrow(new PolicyStateException("Policy 7 cannot move from PENDING to LAPSED"));

        this.mockMvc.perform(withKey(post("/v1/policies/7/lapse"), SIMULATOR_KEY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Invalid policy state"))
                .andExpect(jsonPath("$.detail").value("Policy 7 cannot move from PENDING to LAPSED"));
    }

    @Test
    void transitionEndpointsCallTheService() throws Exception {
        when(this.service.activate(7L)).thenReturn(policy());
        when(this.service.cancel(7L)).thenReturn(policy());
        when(this.service.expire(7L)).thenReturn(policy());

        for (String action : new String[] { "activate", "cancel", "expire" }) {
            this.mockMvc.perform(withKey(post("/v1/policies/7/" + action), SIMULATOR_KEY))
                    .andExpect(status().isOk());
        }
        verify(this.service).activate(7L);
        verify(this.service).cancel(7L);
        verify(this.service).expire(7L);
    }

    @Test
    void extractorKeyIs403AndNoKeyIs401() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/policies/7/activate"), EXTRACTOR_KEY))
                .andExpect(status().isForbidden());
        this.mockMvc.perform(post("/v1/policies/7/activate"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(this.service);
    }

    private static MockHttpServletRequestBuilder withKey(MockHttpServletRequestBuilder request, String key) {
        return request.header(HttpHeaders.AUTHORIZATION, "ApiKey " + key).contentType(MediaType.APPLICATION_JSON);
    }

    private static Policy policy() {
        Policy policy = new Policy(42L, PolicyType.HOME, new BigDecimal("120.50"), BillingFrequency.MONTHLY,
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31));
        ReflectionTestUtils.setField(policy, "policyId", 7L);   // as if persisted
        return policy;
    }
}
