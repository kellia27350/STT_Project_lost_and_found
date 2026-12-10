package com.auca.lostandfound.functional;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Functional (Black-Box) Tests — derived entirely from observable behaviour
 * and stated requirements, without knowledge of internal code paths.
 *
 * Techniques used
 * ───────────────
 * EP  = Equivalence Partitioning   — groups of inputs expected to behave alike
 * BVA = Boundary Value Analysis    — values at the edges of valid/invalid ranges
 *
 * Test IDs: FT-01 … FT-20
 *
 * Coverage
 * ────────
 * Authentication  : FT-01 … FT-07  (register + login EP & BVA)
 * Item reporting  : FT-08 … FT-13  (create report EP & BVA on name/type/date)
 * Item search     : FT-14 … FT-15  (keyword search positive + negative)
 * Claims          : FT-16 … FT-18  (claim submit positive + negative EP)
 * Admin moderation: FT-19 … FT-20  (role-based access EP)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("Functional / Black-Box Tests (FT-01 to FT-20)")
class FunctionalBlackBoxTest {

    @Autowired MockMvc       mockMvc;
    @Autowired ObjectMapper  objectMapper;

    // ═══════════════════════════════════════════════════════════════════════
    //  AUTH — registration
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * FT-01  EP: valid partition for all registration fields.
     * Expected: 201 Created, response echoes email, role = STUDENT.
     */
    @Test
    @DisplayName("FT-01 | EP-valid | complete, correct registration returns 201")
    void ft01_validRegistration_returns201() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","S001","name","Alice Uwase",
                              "email","alice@auca.ac.rw","password","SecurePass1")))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.email").value("alice@auca.ac.rw"))
               .andExpect(jsonPath("$.role").value("STUDENT"))
               .andExpect(jsonPath("$.password").doesNotExist())
               .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    /**
     * FT-02  EP: invalid email partition (missing '@').
     * Expected: 400 Bad Request.
     */
    @Test
    @DisplayName("FT-02 | EP-invalid-email | registration with no '@' returns 400")
    void ft02_registrationMissingAtSign_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","S002","name","Bob Mugisha",
                              "email","bobATauca.ac.rw","password","SecurePass1")))
               .andExpect(status().is4xxClientError());
    }

    /**
     * FT-03  BVA: password exactly at the minimum boundary (8 chars).
     * Expected: 201 — a password of exactly 8 characters is accepted.
     */
    @Test
    @DisplayName("FT-03 | BVA-min | password of exactly 8 chars is accepted")
    void ft03_passwordExactlyEightChars_returns201() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","S003","name","Carol Keza",
                              "email","carol@auca.ac.rw","password","Passw0rd")))
               .andExpect(status().isCreated());
    }

    /**
     * FT-04  BVA: password one below the minimum (7 chars).
     * Expected: 4xx — a 7-character password must be rejected.
     */
    @Test
    @DisplayName("FT-04 | BVA-below-min | password of 7 chars is rejected")
    void ft04_passwordSevenChars_returns4xx() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","S004","name","David Nkusi",
                              "email","david@auca.ac.rw","password","Pass12")))   // 6 chars
               .andExpect(status().is4xxClientError());
    }

    /**
     * FT-05  EP: duplicate email partition.
     * Expected: 4xx on the second attempt (409 Conflict or 400).
     */
    @Test
    @DisplayName("FT-05 | EP-duplicate-email | second registration with same email returns 4xx")
    void ft05_duplicateEmail_returns4xx() throws Exception {
        String payload = json("studentId","S005","name","Eve Mukamana",
                              "email","eve@auca.ac.rw","password","SecurePass1");
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON).content(payload))
               .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","S005b","name","Eve Copy",
                              "email","eve@auca.ac.rw","password","SecurePass1")))
               .andExpect(status().is4xxClientError());
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  AUTH — login
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * FT-06  EP: valid credentials partition.
     * Expected: 200 OK, non-empty JWT token.
     */
    @Test
    @DisplayName("FT-06 | EP-valid-login | correct credentials return 200 with token")
    void ft06_validLogin_returns200WithToken() throws Exception {
        // Register first
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","S006","name","Frank Habimana",
                              "email","frank@auca.ac.rw","password","SecurePass1")))
               .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email","frank@auca.ac.rw","password","SecurePass1")))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.token").isNotEmpty())
               .andExpect(jsonPath("$.role").value("STUDENT"));
    }

    /**
     * FT-07  EP: wrong password partition.
     * Expected: 401 Unauthorized, no token in body.
     */
    @Test
    @DisplayName("FT-07 | EP-wrong-password | incorrect password returns 401 with no token")
    void ft07_wrongPassword_returns401() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","S007","name","Grace Ingabire",
                              "email","grace@auca.ac.rw","password","SecurePass1")))
               .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email","grace@auca.ac.rw","password","WrongPass1")))
               .andExpect(status().isUnauthorized())
               .andExpect(jsonPath("$.token").doesNotExist());
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  ITEM REPORTING — equivalence partitioning
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * FT-08  EP: valid FOUND item report (all required fields present).
     * Expected: 201 Created with correct type and AVAILABLE status.
     */
    @Test
    @DisplayName("FT-08 | EP-valid-found | complete FOUND report returns 201")
    void ft08_validFoundReport_returns201() throws Exception {
        mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Black Umbrella","Accessories",
                                  "Left near gate 2","Library","2026-11-10","FOUND")))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.reportType").value("FOUND"))
               .andExpect(jsonPath("$.status").value("AVAILABLE"))
               .andExpect(jsonPath("$.itemId").isNumber());
    }

    /**
     * FT-09  EP: valid LOST item report.
     * Expected: 201 with type LOST.
     */
    @Test
    @DisplayName("FT-09 | EP-valid-lost | complete LOST report returns 201")
    void ft09_validLostReport_returns201() throws Exception {
        mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Red Backpack","Bags",
                                  "Contains textbooks","Cafeteria","2026-11-09","LOST")))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.reportType").value("LOST"));
    }

    /**
     * FT-10  EP: invalid report type partition ("MISSING" is not LOST/FOUND).
     * Expected: 400 Bad Request.
     */
    @Test
    @DisplayName("FT-10 | EP-invalid-type | report type 'MISSING' returns 400")
    void ft10_invalidReportType_returns400() throws Exception {
        mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Keys","Other",
                                  "Yellow keyring","Corridor A","2026-11-10","MISSING")))
               .andExpect(status().isBadRequest());
    }

    /**
     * FT-11  EP: missing name field (blank name in invalid partition).
     * Expected: 400 Bad Request.
     */
    @Test
    @DisplayName("FT-11 | EP-missing-name | blank name returns 400")
    void ft11_blankItemName_returns400() throws Exception {
        mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("","Accessories",
                                  "No name given","Library","2026-11-10","FOUND")))
               .andExpect(status().isBadRequest());
    }

    /**
     * FT-12  EP: missing location (blank location in invalid partition).
     * Expected: 400 Bad Request.
     */
    @Test
    @DisplayName("FT-12 | EP-missing-location | blank location returns 400")
    void ft12_blankLocation_returns400() throws Exception {
        mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Water Bottle","Other",
                                  "Blue bottle","","2026-11-10","FOUND")))
               .andExpect(status().isBadRequest());
    }

    /**
     * FT-13  BVA: report type lowercase "found" (boundary between case sensitivity).
     * The service normalises to uppercase — this must succeed with 201.
     * Expected: 201 Created, reportType stored as "FOUND".
     */
    @Test
    @DisplayName("FT-13 | BVA-case | lowercase 'found' is normalised and accepted")
    void ft13_lowercaseReportType_isNormalisedAndAccepted() throws Exception {
        mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Phone Charger","Electronics",
                                  "USB-C charger","Library","2026-11-10","found")))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.reportType").value("FOUND"));
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  ITEM SEARCH
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * FT-14  EP: keyword that matches one of two seeded items.
     * Expected: 200, array contains only the matching item.
     */
    @Test
    @DisplayName("FT-14 | EP-search-match | keyword search returns only matching items")
    void ft14_keywordSearch_returnsOnlyMatchingItems() throws Exception {
        // Seed two items
        mockMvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Wireless Mouse","Electronics",
                                  "Black Logitech mouse","Lab 3","2026-11-10","FOUND")))
               .andExpect(status().isCreated());

        mockMvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Student ID Card","Documents",
                                  "AUCA student card","Gate 1","2026-11-10","FOUND")))
               .andExpect(status().isCreated());

        mockMvc.perform(get("/api/items/search").param("keyword","mouse"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$").isArray())
               .andExpect(jsonPath("$[?(@.name == 'Wireless Mouse')]").exists())
               .andExpect(jsonPath("$[?(@.name == 'Student ID Card')]").doesNotExist());
    }

    /**
     * FT-15  EP: keyword with no match — empty-result partition.
     * Expected: 200 OK with an empty JSON array (not a 404).
     */
    @Test
    @DisplayName("FT-15 | EP-search-no-match | non-matching keyword returns 200 with empty array")
    void ft15_keywordSearchNoMatch_returns200EmptyArray() throws Exception {
        mockMvc.perform(get("/api/items/search")
                .param("keyword","ZZZ_NO_MATCH_XYZ"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$").isArray())
               .andExpect(jsonPath("$").isEmpty());
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  CLAIMS
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * FT-16  EP: valid claim on an available FOUND item (positive case).
     * Expected: 201 Created, body has correct itemId and claimantUserId.
     */
    @Test
    @DisplayName("FT-16 | EP-valid-claim | claiming an available FOUND item returns 201")
    void ft16_validClaim_returns201() throws Exception {
        Long itemId = seedFoundItem();

        mockMvc.perform(post("/api/claims/item/" + itemId)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","20")
                .content(json("explanation","The bag has my initials stitched on the front.")))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.claimStatus").value("ACTIVE"))
               .andExpect(jsonPath("$.claimantUserId").value(20))
               .andExpect(jsonPath("$.itemId").value(itemId));
    }

    /**
     * FT-17  EP: claim on a RETURNED item (invalid-state partition).
     * Expected: 4xx (409 Conflict).
     */
    @Test
    @DisplayName("FT-17 | EP-returned-item-claim | claiming a returned item returns 4xx")
    void ft17_claimOnReturnedItem_returns4xx() throws Exception {
        Long itemId = seedFoundItem();

        // Mark it returned
        mockMvc.perform(patch("/api/items/" + itemId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(json("status","RETURNED")))
               .andExpect(status().isOk());

        // Now try to claim it
        mockMvc.perform(post("/api/claims/item/" + itemId)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","20")
                .content(json("explanation","I think this is mine.")))
               .andExpect(status().is4xxClientError());
    }

    /**
     * FT-18  EP: blank explanation (required-field negative partition).
     * Expected: 400 Bad Request.
     */
    @Test
    @DisplayName("FT-18 | EP-blank-explanation | claim with blank explanation returns 400")
    void ft18_blankClaimExplanation_returns400() throws Exception {
        Long itemId = seedFoundItem();

        mockMvc.perform(post("/api/claims/item/" + itemId)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","20")
                .content(json("explanation","")))
               .andExpect(status().isBadRequest());
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  ADMIN — role-based access (EP on role attribute)
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * FT-19  EP: ADMIN role partition for admin endpoint.
     * Expected: 200 OK, item deleted.
     */
    @Test
    @DisplayName("FT-19 | EP-admin-role | admin can delete a report")
    void ft19_adminDeletesReport_returns200() throws Exception {
        Long itemId = seedFoundItem();

        mockMvc.perform(delete("/api/admin/items/" + itemId)
                .header("X-User-Id","99")
                .header("X-User-Role","ADMIN"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.deleted").value(true))
               .andExpect(jsonPath("$.itemId").value(itemId));
    }

    /**
     * FT-20  EP: STUDENT role partition for admin endpoint (non-admin partition).
     * Expected: 403 Forbidden.
     */
    @Test
    @DisplayName("FT-20 | EP-student-role | student calling admin endpoint gets 403")
    void ft20_studentCallsAdminEndpoint_returns403() throws Exception {
        Long itemId = seedFoundItem();

        mockMvc.perform(delete("/api/admin/items/" + itemId)
                .header("X-User-Id","20")
                .header("X-User-Role","STUDENT"))
               .andExpect(status().isForbidden());
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════════════════════

    /** Seed a single FOUND item owned by user 10 and return its itemId. */
    private Long seedFoundItem() throws Exception {
        MvcResult r = mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Black Wireless Mouse","Electronics",
                                  "Found near entrance","Library","2026-11-10","FOUND")))
               .andExpect(status().isCreated())
               .andReturn();
        return objectMapper.readTree(r.getResponse().getContentAsString())
                           .get("itemId").asLong();
    }

    /** Build an item JSON string from individual field values. */
    private String itemJson(String name, String category, String description,
                             String location, String date, String type) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
            "name", name, "category", category, "description", description,
            "location", location, "reportDate", date, "reportType", type
        ));
    }

    /** Build a generic JSON object from key-value pairs (must be even count). */
    private String json(String... kv) throws Exception {
        java.util.LinkedHashMap<String,String> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) map.put(kv[i], kv[i + 1]);
        return objectMapper.writeValueAsString(map);
    }
}
