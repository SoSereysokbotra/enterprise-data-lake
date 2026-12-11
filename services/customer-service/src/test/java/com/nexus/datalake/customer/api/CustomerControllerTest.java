package com.nexus.datalake.customer.api;

import java.time.LocalDate;

import com.nexus.datalake.common.autoconfigure.NexusCommonAutoConfiguration;
import com.nexus.datalake.customer.config.SecurityConfig;
import com.nexus.datalake.customer.domain.Customer;
import com.nexus.datalake.customer.service.CustomerChanges;
import com.nexus.datalake.customer.service.CustomerNotFoundException;
import com.nexus.datalake.customer.service.CustomerService;
import com.nexus.datalake.customer.service.NewCustomer;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = CustomerController.class, properties = {
        "nexus.security.api-keys.simulator=" + CustomerControllerTest.SIMULATOR_KEY,
        "nexus.security.api-keys.extractor=" + CustomerControllerTest.EXTRACTOR_KEY })
@Import(SecurityConfig.class)
@ImportAutoConfiguration(NexusCommonAutoConfiguration.class)
class CustomerControllerTest {

    static final String SIMULATOR_KEY = "test-simulator-key";

    static final String EXTRACTOR_KEY = "test-extractor-key";

    private static final String VALID_CREATE = """
            {"firstName": "Ada", "lastName": "Lovelace", "email": "ada@example.com",
             "countryCode": "GB", "registrationDate": "2026-12-01"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerService service;

    // ---- security ----

    @Test
    void requestWithoutKeyIs401() throws Exception {
        this.mockMvc.perform(post("/v1/customers").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "ApiKey"));
        verifyNoInteractions(this.service);
    }

    @Test
    void unknownKeyIs401() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/customers"), "wrong-key").content(VALID_CREATE))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void extractorKeyCannotUseCustomerApi() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/customers"), EXTRACTOR_KEY).content(VALID_CREATE))
                .andExpect(status().isForbidden());
        verifyNoInteractions(this.service);
    }

    // ---- create ----

    @Test
    void createReturns201WithLocation() throws Exception {
        when(this.service.create(any(NewCustomer.class))).thenReturn(customer());

        this.mockMvc.perform(withKey(post("/v1/customers"), SIMULATOR_KEY).content(VALID_CREATE))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/v1/customers/7"))
                .andExpect(jsonPath("$.firstName").value("Ada"))
                .andExpect(jsonPath("$.registrationDate").value("2026-12-01"));
    }

    @Test
    void createAcceptsAMalformedEmailInV1() throws Exception {
        when(this.service.create(any(NewCustomer.class))).thenReturn(customer());

        this.mockMvc.perform(withKey(post("/v1/customers"), SIMULATOR_KEY).content("""
                {"firstName": "Ada", "lastName": "Lovelace", "email": "not-an-email",
                 "registrationDate": "2026-12-01"}"""))
                .andExpect(status().isCreated());
    }

    @Test
    void createRejectsMissingRequiredFieldsWithFieldErrors() throws Exception {
        this.mockMvc.perform(withKey(post("/v1/customers"), SIMULATOR_KEY).content("""
                {"firstName": " ", "email": "", "countryCode": "usa"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid request"))
                .andExpect(jsonPath("$.errors.firstName").exists())
                .andExpect(jsonPath("$.errors.lastName").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.countryCode").exists())
                .andExpect(jsonPath("$.errors.registrationDate").exists());
        verifyNoInteractions(this.service);
    }

    // ---- read, update, delete ----

    @Test
    void unknownCustomerIs404ProblemDetail() throws Exception {
        when(this.service.get(42L)).thenThrow(new CustomerNotFoundException(42L));

        this.mockMvc.perform(withKey(get("/v1/customers/42"), SIMULATOR_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Customer not found"))
                .andExpect(jsonPath("$.detail").value("Customer 42 does not exist"));
    }

    @Test
    void patchRejectsBlankingARequiredField() throws Exception {
        this.mockMvc.perform(withKey(patch("/v1/customers/7"), SIMULATOR_KEY).content("""
                {"lastName": "   "}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.lastName").exists());
        verifyNoInteractions(this.service);
    }

    @Test
    void patchPassesOnlyTheGivenFields() throws Exception {
        when(this.service.update(eq(7L), any(CustomerChanges.class))).thenReturn(customer());

        this.mockMvc.perform(withKey(patch("/v1/customers/7"), SIMULATOR_KEY).content("""
                {"city": "Paris"}"""))
                .andExpect(status().isOk());
        verify(this.service).update(7L,
                new CustomerChanges(null, null, null, null, null, null, "Paris", null));
    }

    @Test
    void deleteReturns204AndUnknownIdIs404() throws Exception {
        this.mockMvc.perform(withKey(delete("/v1/customers/7"), SIMULATOR_KEY))
                .andExpect(status().isNoContent());

        doThrow(new CustomerNotFoundException(8L)).when(this.service).delete(8L);
        this.mockMvc.perform(withKey(delete("/v1/customers/8"), SIMULATOR_KEY))
                .andExpect(status().isNotFound());
    }

    private static MockHttpServletRequestBuilder withKey(MockHttpServletRequestBuilder request, String key) {
        return request.header(HttpHeaders.AUTHORIZATION, "ApiKey " + key).contentType(MediaType.APPLICATION_JSON);
    }

    private static Customer customer() {
        Customer customer = new Customer("Ada", "Lovelace", "ada@example.com", LocalDate.of(2026, 12, 1));
        ReflectionTestUtils.setField(customer, "customerId", 7L);   // as if persisted
        return customer;
    }
}
