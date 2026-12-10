package com.auca.lostandfound.system;

import com.fasterxml.jackson.databind.JsonNode;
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

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Overall System Tests — end-to-end workflows that cross every layer
 * (HTTP → Security → Controller → Service → Repository → H2).
 *
 * Nonfunctional checks are included where MockMvc makes them feasible:
 *   • Response-time guard on the main browsing endpoint (ST-05)
 *   • Security boundary: unauthenticated access to protected routes (ST-06)
 *   • 404 handling for unknown resources (ST-04)
 *
 * Test IDs: ST-01 … ST-07
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("System Tests — end-to-end workflows (ST-01 to ST-07)")
class SystemTest {

    @Autowired MockMvc      mockMvc;
    @Autowired ObjectMapper objectMapper;

    // ───────────────────────────────────────────────────────────────────────
    // ST-01  Full happy-path: register → login → post Found → claim → return
    // ───────────────────────────────────────────────────────────────────────

    /**
     * ST-01
     * This is the canonical end-to-end workflow of the Campus Lost and Found system:
     *
     *   1. Finder registers an account.
     *   2. Owner registers a separate account.
     *   3. Finder logs in and receives a JWT token.
     *   4. Finder posts a FOUND item report (using the userId from the login response).
     *   5. Owner submits a claim on the found item.
     *   6. Finder marks the item as RETURNED (handover complete).
     *   7. System confirms the item is RETURNED and no further claims are possible.
     *
     * Every step must succeed with the documented HTTP status code.
     * The final state of the database (item = RETURNED) is verified via the PATCH response.
     */
    @Test
    @DisplayName("ST-01 | full happy-path: register → login → found report → claim → return")
    void st01_fullHappyPath_registerLoginReportClaimReturn() throws Exception {

        // ── Step 1: Finder registers ─────────────────────────────────────
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","ST001","name","Finder Student",
                              "email","finder@auca.ac.rw","password","Finder@2026")))
               .andExpect(status().isCreated());

        // ── Step 2: Owner registers ──────────────────────────────────────
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","ST002","name","Owner Student",
                              "email","owner@auca.ac.rw","password","Owner@2026")))
               .andExpect(status().isCreated());

        // ── Step 3: Finder logs in — capture userId ───────────────────────
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email","finder@auca.ac.rw","password","Finder@2026")))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.token").isNotEmpty())
               .andReturn();

        JsonNode loginBody = objectMapper.readTree(
                loginResult.getResponse().getContentAsString());
        long finderUserId = loginBody.get("userId").asLong();
        assertTrue(finderUserId > 0, "Login must return a positive userId.");

        // ── Step 4: Finder posts a FOUND item report ───────────────────────
        MvcResult itemResult = mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", String.valueOf(finderUserId))
                .content(itemJson("Black Wireless Mouse","Electronics",
                                  "Found near the main entrance desk",
                                  "Library","2026-11-10","FOUND")))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.reportType").value("FOUND"))
               .andExpect(jsonPath("$.status").value("AVAILABLE"))
               .andReturn();

        JsonNode itemBody = objectMapper.readTree(
                itemResult.getResponse().getContentAsString());
        long itemId = itemBody.get("itemId").asLong();
        assertTrue(itemId > 0, "POST /api/items must return a positive itemId.");

        // ── Step 5: Owner logs in and submits a claim ─────────────────────
        MvcResult ownerLogin = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email","owner@auca.ac.rw","password","Owner@2026")))
               .andExpect(status().isOk())
               .andReturn();
        long ownerUserId = objectMapper.readTree(
                ownerLogin.getResponse().getContentAsString())
                .get("userId").asLong();

        mockMvc.perform(post("/api/claims/item/" + itemId)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", String.valueOf(ownerUserId))
                .content(json("explanation",
                              "The mouse has a blue sticker with my initials underneath.")))
               .andExpect(status().isCreated())
               .andExpect(jsonPath("$.claimStatus").value("ACTIVE"))
               .andExpect(jsonPath("$.itemId").value(itemId));

        // ── Step 6: Finder marks the item as RETURNED ─────────────────────
        mockMvc.perform(patch("/api/items/" + itemId + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", String.valueOf(finderUserId))
                .content(json("status","RETURNED")))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.status").value("RETURNED"))
               .andExpect(jsonPath("$.itemId").value(itemId));

        // ── Step 7: Attempting a new claim on a RETURNED item is refused ───
        mockMvc.perform(post("/api/claims/item/" + itemId)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", String.valueOf(ownerUserId))
                .content(json("explanation","I want to claim it again.")))
               .andExpect(status().is4xxClientError());
    }

    // ───────────────────────────────────────────────────────────────────────
    // ST-02  Lost-item workflow: register → login → post Lost → list appears
    // ───────────────────────────────────────────────────────────────────────

    /**
     * ST-02
     * A student who lost something posts a LOST report and then verifies
     * it appears in the public item listing filtered by type=LOST.
     */
    @Test
    @DisplayName("ST-02 | lost-item workflow: register → login → LOST report → visible in listing")
    void st02_lostItemWorkflow_reportAppearsInPublicListing() throws Exception {
        // Register and seed a Lost item
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","ST003","name","Lost Student",
                              "email","lost@auca.ac.rw","password","Lost@2026")))
               .andExpect(status().isCreated());

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email","lost@auca.ac.rw","password","Lost@2026")))
               .andExpect(status().isOk()).andReturn();
        long userId = objectMapper.readTree(login.getResponse().getContentAsString())
                                  .get("userId").asLong();

        mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id", String.valueOf(userId))
                .content(itemJson("Blue Notebook","Books",
                                  "A5 spiral notebook with my name on p.1",
                                  "Classroom B12","2026-11-09","LOST")))
               .andExpect(status().isCreated());

        // Public listing filtered to LOST must include this report
        mockMvc.perform(get("/api/items").param("type","LOST"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$[?(@.name == 'Blue Notebook')]").exists())
               .andExpect(jsonPath("$[?(@.reportType == 'LOST')]").exists());
    }

    // ───────────────────────────────────────────────────────────────────────
    // ST-03  Admin moderation workflow: post report → admin deletes it
    // ───────────────────────────────────────────────────────────────────────

    /**
     * ST-03
     * A student posts a report; the administrator reviews it and removes it
     * because it is a duplicate/inappropriate posting.
     * After deletion the item must no longer appear in search results.
     */
    @Test
    @DisplayName("ST-03 | admin moderation: student posts report → admin removes it → no longer searchable")
    void st03_adminModerationWorkflow_deletedItemNotSearchable() throws Exception {
        // Student posts a Found report
        MvcResult r = mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","30")
                .content(itemJson("Old Textbook","Books",
                                  "Cover is torn","Storage Room","2026-11-08","FOUND")))
               .andExpect(status().isCreated()).andReturn();
        long itemId = objectMapper.readTree(r.getResponse().getContentAsString())
                                  .get("itemId").asLong();

        // Admin deletes it
        mockMvc.perform(delete("/api/admin/items/" + itemId)
                .header("X-User-Id","99")
                .header("X-User-Role","ADMIN"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.deleted").value(true));

        // The keyword "Textbook" must no longer return this item
        mockMvc.perform(get("/api/items/search").param("keyword","Textbook"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$[?(@.itemId == " + itemId + ")]").doesNotExist());
    }

    // ───────────────────────────────────────────────────────────────────────
    // ST-04  Nonfunctional — 404 for unknown item ID
    // ───────────────────────────────────────────────────────────────────────

    /**
     * ST-04
     * Requesting a resource that does not exist must return 404 Not Found,
     * not an unhandled 500.  This verifies the system handles missing data
     * gracefully at every layer.
     */
    @Test
    @DisplayName("ST-04 | nonfunctional-404 | claiming a non-existent item returns 404")
    void st04_claimOnNonExistentItem_returns404() throws Exception {
        mockMvc.perform(post("/api/claims/item/999999")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(json("explanation","I think it is mine.")))
               .andExpect(status().isNotFound());
    }

    // ───────────────────────────────────────────────────────────────────────
    // ST-05  Nonfunctional — response time on item listing
    // ───────────────────────────────────────────────────────────────────────

    /**
     * ST-05
     * The public item listing endpoint must respond within an acceptable
     * time even with a small data set.  We use a generous 2-second threshold
     * appropriate for an H2 in-memory test environment.
     *
     * This verifies the system does not have obvious performance bottlenecks
     * in the main browsing path.
     */
    @Test
    @DisplayName("ST-05 | nonfunctional-perf | GET /api/items responds within 2 seconds")
    void st05_itemListingResponseTime_isUnder2Seconds() throws Exception {
        // Seed three items
        for (int i = 1; i <= 3; i++) {
            mockMvc.perform(post("/api/items")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","10")
                    .content(itemJson("Item " + i,"Electronics",
                                      "Description " + i,"Location " + i,
                                      "2026-11-0" + i,"FOUND")))
                   .andExpect(status().isCreated());
        }

        long start = System.currentTimeMillis();
        mockMvc.perform(get("/api/items"))
               .andExpect(status().isOk());
        long elapsed = System.currentTimeMillis() - start;

        assertTrue(elapsed < 2000,
            "GET /api/items must respond in under 2000 ms (took " + elapsed + " ms).");
    }

    // ───────────────────────────────────────────────────────────────────────
    // ST-06  Nonfunctional — unauthenticated access to protected endpoint
    // ───────────────────────────────────────────────────────────────────────

    /**
     * ST-06
     * No auth headers at all when calling a protected POST endpoint must
     * result in 401 or 403 — never a 200 or 500.
     * This confirms the security filter is engaged for every request.
     */
    @Test
    @DisplayName("ST-06 | nonfunctional-security | no-auth POST to /api/items returns 401 or 403")
    void st06_unauthenticatedPost_isRefused() throws Exception {
        MvcResult r = mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                // No X-User-Id header — no authentication at all
                .content(itemJson("Stolen Wallet","Accessories",
                                  "No auth test","Corridor","2026-11-10","FOUND")))
               .andReturn();

        int status = r.getResponse().getStatus();
        assertTrue(status == 401 || status == 403,
            "Unauthenticated POST /api/items must return 401 or 403, got " + status);
    }

    // ───────────────────────────────────────────────────────────────────────
    // ST-07  Duplicate-claim guard within the full system context
    // ───────────────────────────────────────────────────────────────────────

    /**
     * ST-07
     * Verifies that the duplicate-claim business rule holds end-to-end:
     * the same student submitting a second claim on the same item while the
     * first is still ACTIVE is rejected at every layer.
     */
    @Test
    @DisplayName("ST-07 | system-duplicate-claim | second active claim by same student is rejected")
    void st07_duplicateClaimAcrossAllLayers_isRejected() throws Exception {
        // Post a FOUND item
        MvcResult r = mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","50")
                .content(itemJson("Glasses Case","Accessories",
                                  "Brown leather case","Admin Block","2026-11-10","FOUND")))
               .andExpect(status().isCreated()).andReturn();
        long itemId = objectMapper.readTree(r.getResponse().getContentAsString())
                                  .get("itemId").asLong();

        // First claim — must succeed
        mockMvc.perform(post("/api/claims/item/" + itemId)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","60")
                .content(json("explanation","I recognise the scratch on the hinge.")))
               .andExpect(status().isCreated());

        // Second claim from the same student — must be rejected
        mockMvc.perform(post("/api/claims/item/" + itemId)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","60")
                .content(json("explanation","Let me try again.")))
               .andExpect(status().is4xxClientError());
    }

    // ───────────────────────────────────────────────────────────────────────
    // Helpers
    // ───────────────────────────────────────────────────────────────────────

    private String itemJson(String name, String category, String description,
                             String location, String date, String type) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
            "name", name, "category", category, "description", description,
            "location", location, "reportDate", date, "reportType", type
        ));
    }

    private String json(String... kv) throws Exception {
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return objectMapper.writeValueAsString(m);
    }
}
