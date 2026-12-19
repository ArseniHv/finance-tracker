package com.financetracker.backend;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.financetracker.backend.dto.AuthResponse;
import com.financetracker.backend.dto.BudgetResponse;
import com.financetracker.backend.dto.CategoryResponse;
import com.financetracker.backend.dto.TransactionResponse;

/**
 * The whole backend against a real PostgreSQL (Testcontainers): Flyway migrations, JWT auth,
 * the REST endpoints and per-user data isolation.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiIntegrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    TestRestTemplate rest;

    private String token;

    @BeforeEach
    void registerFreshUser() {
        token = register(uniqueEmail()).token();
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private AuthResponse register(String email) {
        ResponseEntity<AuthResponse> r = rest.postForEntity("/api/auth/register",
                Map.of("fullName", "Test User", "email", email, "password", "correct-horse"), AuthResponse.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return r.getBody();
    }

    private static HttpHeaders bearer(String jwt) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(jwt);
        return h;
    }

    private <T> ResponseEntity<T> call(HttpMethod method, String path, Object body, String jwt, Class<T> type) {
        return rest.exchange(path, method, new HttpEntity<>(body, bearer(jwt)), type);
    }

    private CategoryResponse createCategory(String jwt, String name) {
        ResponseEntity<CategoryResponse> r = call(HttpMethod.POST, "/api/categories",
                Map.of("name", name, "color", "#6366f1"), jwt, CategoryResponse.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return r.getBody();
    }

    private TransactionResponse createTransaction(String jwt, String type, String amount, String date,
                                                  Long categoryId, String description) {
        Map<String, Object> body = new java.util.HashMap<>(Map.of(
                "amount", amount, "type", type, "date", date, "description", description));
        if (categoryId != null) {
            body.put("categoryId", categoryId);
        }
        ResponseEntity<TransactionResponse> r =
                call(HttpMethod.POST, "/api/transactions", body, jwt, TransactionResponse.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return r.getBody();
    }

    // ── auth ─────────────────────────────────────────────────────────────────

    @Test
    void loginReturnsAWorkingToken() {
        String email = uniqueEmail();
        register(email);

        ResponseEntity<AuthResponse> login = rest.postForEntity("/api/auth/login",
                Map.of("email", email, "password", "correct-horse"), AuthResponse.class);

        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(call(HttpMethod.GET, "/api/categories", null, login.getBody().token(), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void wrongPasswordIs401() {
        String email = uniqueEmail();
        register(email);

        ResponseEntity<String> r = rest.postForEntity("/api/auth/login",
                Map.of("email", email, "password", "wrong-password"), String.class);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void duplicateEmailIs409() {
        String email = uniqueEmail();
        register(email);

        ResponseEntity<String> r = rest.postForEntity("/api/auth/register",
                Map.of("fullName", "Someone", "email", email, "password", "another-pass"), String.class);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void shortPasswordIsRejected() {
        ResponseEntity<String> r = rest.postForEntity("/api/auth/register",
                Map.of("fullName", "Someone", "email", uniqueEmail(), "password", "short"), String.class);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void missingOrInvalidTokenIs401SoTheFrontendLogsOut() {
        assertThat(rest.getForEntity("/api/transactions", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(call(HttpMethod.GET, "/api/transactions", null, "not.a.jwt", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // ── categories, transactions, budgets ────────────────────────────────────

    @Test
    void invalidCategoryColourIs400() {
        ResponseEntity<String> r = call(HttpMethod.POST, "/api/categories",
                Map.of("name", "Food", "color", "red"), token, String.class);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void budgetSpentCountsOnlyThatCategoriesExpensesInThatMonth() {
        CategoryResponse food = createCategory(token, "Food");
        CategoryResponse rent = createCategory(token, "Rent");
        createTransaction(token, "EXPENSE", "40.50", "2026-03-01", food.id(), "groceries");
        createTransaction(token, "EXPENSE", "9.50", "2026-03-31", food.id(), "snacks");
        createTransaction(token, "EXPENSE", "100.00", "2026-04-01", food.id(), "next month");
        createTransaction(token, "INCOME", "500.00", "2026-03-10", food.id(), "refund, not spending");
        createTransaction(token, "EXPENSE", "1200.00", "2026-03-05", rent.id(), "other category");

        ResponseEntity<BudgetResponse> created = call(HttpMethod.POST, "/api/budgets",
                Map.of("amount", "200.00", "month", 3, "year", 2026, "categoryId", food.id()),
                token, BudgetResponse.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<List<BudgetResponse>> budgets = rest.exchange("/api/budgets?month=3&year=2026",
                HttpMethod.GET, new HttpEntity<>(bearer(token)), new ParameterizedTypeReference<>() {});
        assertThat(budgets.getBody()).singleElement().satisfies(b -> {
            assertThat(b.category().name()).isEqualTo("Food");
            assertThat(b.spent()).isEqualByComparingTo(new BigDecimal("50.00"));
        });
    }

    @Test
    void transactionUpdateAndDelete() {
        TransactionResponse t = createTransaction(token, "EXPENSE", "10.00", "2026-03-01", null, "coffee");

        ResponseEntity<TransactionResponse> updated = call(HttpMethod.PUT, "/api/transactions/" + t.id(),
                Map.of("amount", "12.00", "type", "EXPENSE", "date", "2026-03-02", "description", "coffee x2"),
                token, TransactionResponse.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody().amount()).isEqualByComparingTo("12.00");

        assertThat(call(HttpMethod.DELETE, "/api/transactions/" + t.id(), null, token, Void.class)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(call(HttpMethod.GET, "/api/transactions", null, token, TransactionResponse[].class)
                .getBody()).isEmpty();
    }

    // ── isolation between users ──────────────────────────────────────────────

    @Test
    void usersCannotSeeOrChangeEachOthersData() {
        CategoryResponse aliceFood = createCategory(token, "Food");
        TransactionResponse aliceTx = createTransaction(token, "EXPENSE", "25.00", "2026-03-01",
                aliceFood.id(), "alice's lunch");
        String bob = register(uniqueEmail()).token();

        assertThat(call(HttpMethod.GET, "/api/transactions", null, bob, TransactionResponse[].class).getBody())
                .isEmpty();
        assertThat(call(HttpMethod.GET, "/api/categories", null, bob, CategoryResponse[].class).getBody())
                .isEmpty();
        assertThat(call(HttpMethod.DELETE, "/api/transactions/" + aliceTx.id(), null, bob, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(call(HttpMethod.PUT, "/api/transactions/" + aliceTx.id(),
                Map.of("amount", "1.00", "type", "EXPENSE", "date", "2026-03-01"), bob, String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        // Bob can't file a transaction under Alice's category either
        assertThat(call(HttpMethod.POST, "/api/transactions",
                Map.of("amount", "1.00", "type", "EXPENSE", "date", "2026-03-01", "categoryId", aliceFood.id()),
                bob, String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // Alice's data is untouched
        assertThat(call(HttpMethod.GET, "/api/transactions", null, token, TransactionResponse[].class).getBody())
                .extracting(TransactionResponse::amount).containsExactly(new BigDecimal("25.00"));
    }

    // ── CSV export ───────────────────────────────────────────────────────────

    @Test
    void csvExportQuotesFieldsThatNeedIt() {
        CategoryResponse cat = createCategory(token, "Food, drinks");
        createTransaction(token, "EXPENSE", "7.00", "2026-03-01", cat.id(), "said \"hi\", paid");
        createTransaction(token, "EXPENSE", "3.00", "2026-03-02", null, "=HYPERLINK(\"x\")");

        ResponseEntity<String> csv = call(HttpMethod.GET, "/api/transactions/export/csv", null, token, String.class);

        assertThat(csv.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(csv.getHeaders().getContentType().toString()).startsWith("text/csv");
        List<String> lines = csv.getBody().lines().toList();
        assertThat(lines.get(0)).isEqualTo("id,date,type,amount,category,description");
        assertThat(lines).anyMatch(l -> l.endsWith(",2026-03-01,EXPENSE,7.00,\"Food, drinks\",\"said \"\"hi\"\", paid\""));
        assertThat(lines).anyMatch(l -> l.endsWith(",2026-03-02,EXPENSE,3.00,,\"'=HYPERLINK(\"\"x\"\")\""));
    }
}
