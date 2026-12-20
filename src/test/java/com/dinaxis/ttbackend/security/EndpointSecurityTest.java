package com.dinaxis.ttbackend.security;

import com.dinaxis.ttbackend.controller.*;
import com.dinaxis.ttbackend.model.AppUser;
import com.dinaxis.ttbackend.model.Role;
import com.dinaxis.ttbackend.repository.AppUserRepository;
import com.dinaxis.ttbackend.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// HTTP-level role rules: the real SecurityFilterChain and @PreAuthorize annotations, with every service mocked.
@WebMvcTest(controllers = {OrderController.class, TransactionController.class, CashSessionController.class,
        ProductController.class, InventoryController.class, UserController.class, AuthController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "app.jwt.secret=test-secret-that-is-at-least-32-bytes-long!!",
        "app.cors.origin=http://localhost:5173"})
class EndpointSecurityTest {

    @Autowired MockMvc mvc;
    @Autowired JwtEncoder jwtEncoder;

    @MockitoBean OrderService orderService;
    @MockitoBean TransactionService transactionService;
    @MockitoBean CashSessionService cashSessionService;
    @MockitoBean ProductService productService;
    @MockitoBean InventoryService inventoryService;
    @MockitoBean UserService userService;
    @MockitoBean AuthService authService;
    @MockitoBean AppUserRepository appUserRepository;

    static final String ORDER = "{\"subOrders\":[{\"customerName\":\"Sara\",\"items\":[{\"productId\":1,\"quantity\":1}]}]}";
    static final String OUTCOME = "{\"category\":\"SUPPLIES\",\"amount\":100,\"description\":\"Bolillos\"}";
    static final String CLOSE = "{\"countedCash\":500}";
    static final String PRODUCT = "{\"name\":\"Torta\",\"category\":\"TORTA\",\"price\":85,\"stock\":10}";
    static final String ADJUST = "{\"delta\":5,\"reason\":\"RESTOCK\"}";
    static final String COMPLETE = "{\"status\":\"COMPLETED\",\"paymentMethod\":\"CARD\"}";

    private ResultActions send(MockHttpServletRequestBuilder req, String body) throws Exception {
        return mvc.perform(req.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String tokenFor(String username) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(username).issuedAt(now).expiresAt(now.plus(1, ChronoUnit.HOURS)).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    @Test
    void noTokenGets401AsJson() throws Exception {
        mvc.perform(get("/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void loginIsPublic() throws Exception {
        send(post("/auth/login"), "{\"username\":\"maria\",\"password\":\"tortas123\"}").andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "CASHIER")
    void cashierGets403OnAdminOnlyEndpoints() throws Exception {
        mvc.perform(post("/orders/1/cancel")).andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        mvc.perform(post("/orders/1/suborders/2/cancel")).andExpect(status().isForbidden());
        send(post("/transactions/outcomes"), OUTCOME).andExpect(status().isForbidden());
        send(post("/sessions/open"), "{\"openingCash\":500}").andExpect(status().isForbidden());
        send(post("/sessions/current/close"), CLOSE).andExpect(status().isForbidden());
        mvc.perform(get("/sessions")).andExpect(status().isForbidden());
        send(post("/products"), PRODUCT).andExpect(status().isForbidden());
        send(put("/products/1"), PRODUCT).andExpect(status().isForbidden());
        mvc.perform(delete("/products/1")).andExpect(status().isForbidden());
        mvc.perform(get("/users")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "CASHIER")
    void cashierCanSellAdjustStockAndSeeExpectedCash() throws Exception {
        send(post("/orders"), ORDER).andExpect(status().isCreated());
        send(patch("/orders/1/suborders/2/status"), COMPLETE).andExpect(status().isOk());
        send(post("/products/1/stock-adjustments"), ADJUST).andExpect(status().isCreated());
        mvc.perform(get("/sessions/current")).andExpect(status().isOk());
        mvc.perform(get("/products")).andExpect(status().isOk());
        mvc.perform(get("/transactions")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanCancelAndManage() throws Exception {
        mvc.perform(post("/orders/1/cancel")).andExpect(status().isOk());
        mvc.perform(post("/orders/1/suborders/2/cancel")).andExpect(status().isOk());
        send(post("/transactions/outcomes"), OUTCOME).andExpect(status().isCreated());
        send(post("/sessions/current/close"), CLOSE).andExpect(status().isOk());
        mvc.perform(get("/users")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void statusPatchOnlyAcceptsCompleted() throws Exception {
        mvc.perform(patch("/orders/1/status").param("status", "CANCELED")).andExpect(status().isBadRequest());
        send(patch("/orders/1/suborders/2/status"), "{\"status\":\"CANCELED\"}").andExpect(status().isBadRequest());
    }

    @Test
    void realTokenOfActiveUserIsAcceptedAndRoleComesFromTheDatabase() throws Exception {
        when(appUserRepository.findByUsername("maria")).thenReturn(Optional.of(new AppUser(2, "maria", "hash", Role.CASHIER, true)));
        String token = tokenFor("maria");

        mvc.perform(get("/products").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        mvc.perform(get("/users").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
    }

    @Test
    void tokenOfDeactivatedUserIsRejected() throws Exception {
        when(appUserRepository.findByUsername("maria")).thenReturn(Optional.of(new AppUser(2, "maria", "hash", Role.CASHIER, false)));
        mvc.perform(get("/products").header("Authorization", "Bearer " + tokenFor("maria"))).andExpect(status().isUnauthorized());
    }

    @Test
    void garbageTokenIsRejected() throws Exception {
        mvc.perform(get("/products").header("Authorization", "Bearer not.a.jwt")).andExpect(status().isUnauthorized());
    }
}
