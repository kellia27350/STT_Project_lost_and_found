package com.auca.lostandfound.regression;

import com.auca.lostandfound.dto.ItemRequest;
import com.auca.lostandfound.model.Item;
import com.auca.lostandfound.model.User;
import com.auca.lostandfound.service.ClaimService;
import com.auca.lostandfound.service.ItemService;
import com.auca.lostandfound.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
 * Regression Tests and Retesting
 * ════════════════════════════════════════════════════════════════════════
 *
 * Purpose
 * ───────
 * Each @Nested class here corresponds to one defect that was identified
 * during development, corrected, and then retested.  The structure is:
 *
 *   • originalFailure test  — demonstrates the behaviour that was broken
 *                             (now passes, confirming the fix holds).
 *   • sideEffect test(s)    — previously passing tests that could have been
 *                             broken by the fix; run again to confirm no
 *                             regression was introduced.
 *
 * Defects covered
 * ───────────────
 * DEF-01  LOST items were claimable before the canClaim() guard was added.
 *         Fix: ClaimService.canClaim() checks item.isFound().
 *
 * DEF-02  Duplicate active claims by the same student were not blocked
 *         before canSubmitDuplicateClaim() was added.
 *         Fix: ClaimService.submitClaim() calls canSubmitDuplicateClaim().
 *
 * DEF-03  Blank item names were accepted because validateItemName() lacked
 *         a null/blank guard.
 *         Fix: ItemService.validateItemName() throws on blank input.
 *
 * DEF-04  Student B could modify Student A's report before canModifyReport()
 *         was wired into the ownership check.
 *         Fix: ItemService.canModifyReport() compares creatorUserId.
 *
 * Test IDs: RT-01 … RT-12
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("Regression / Retesting (RT-01 to RT-12)")
class RegressionTest {

    @Autowired MockMvc       mockMvc;
    @Autowired ObjectMapper  objectMapper;
    @Autowired ItemService   itemService;
    @Autowired ClaimService  claimService;
    @Autowired UserService   userService;

    // ════════════════════════════════════════════════════════════════════════
    // DEF-01  LOST items were claimable (canClaim() guard missing)
    // ════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("DEF-01 regression — LOST items must not be claimable")
    class Def01LostItemClaimGuard {

        /**
         * RT-01  Retest of the original failure.
         * Before the fix, POST /api/claims/item/{id} on a LOST item returned 201.
         * After the fix it must return 4xx.
         */
        @Test
        @DisplayName("RT-01 | retest DEF-01 | claiming a LOST item is still rejected after fix")
        void rt01_claimOnLostItem_isStillRejected() throws Exception {
            Long itemId = seedItem("LOST");

            mockMvc.perform(post("/api/claims/item/" + itemId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","20")
                    .content(json("explanation","I believe this is mine.")))
                   .andExpect(status().is4xxClientError());
        }

        /**
         * RT-02  Side-effect check: claiming a FOUND item must still work (not broken
         *        by the LOST-item guard).
         */
        @Test
        @DisplayName("RT-02 | side-effect check | claiming a FOUND item still works after DEF-01 fix")
        void rt02_claimOnFoundItem_stillWorks() throws Exception {
            Long itemId = seedItem("FOUND");

            mockMvc.perform(post("/api/claims/item/" + itemId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","20")
                    .content(json("explanation","I recognise the item by the sticker.")))
                   .andExpect(status().isCreated())
                   .andExpect(jsonPath("$.claimStatus").value("ACTIVE"));
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // DEF-02  Duplicate active claims were not blocked
    // ════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("DEF-02 regression — duplicate active claims must be blocked")
    class Def02DuplicateClaimGuard {

        /**
         * RT-03  Retest of the original failure.
         * Before the fix, a second active claim by the same student was saved.
         * After the fix it must return 4xx.
         */
        @Test
        @DisplayName("RT-03 | retest DEF-02 | second active claim by same student is still blocked")
        void rt03_duplicateClaim_isStillBlocked() throws Exception {
            Long itemId = seedItem("FOUND");
            String payload = json("explanation","I recognise it by the scratch.");

            // First claim — must succeed
            mockMvc.perform(post("/api/claims/item/" + itemId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","30")
                    .content(payload))
                   .andExpect(status().isCreated());

            // Second claim — must still be blocked
            mockMvc.perform(post("/api/claims/item/" + itemId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","30")
                    .content(payload))
                   .andExpect(status().is4xxClientError());
        }

        /**
         * RT-04  Side-effect check: a *different* student can still claim the same
         *        item without being caught by the duplicate guard.
         */
        @Test
        @DisplayName("RT-04 | side-effect check | a different student can still claim the same item")
        void rt04_differentStudentClaim_stillAllowed() throws Exception {
            Long itemId = seedItem("FOUND");

            // Student 30 claims first
            mockMvc.perform(post("/api/claims/item/" + itemId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","30")
                    .content(json("explanation","Blue sticker with my initials.")))
                   .andExpect(status().isCreated());

            // Student 31 — different person — must still be allowed to claim
            mockMvc.perform(post("/api/claims/item/" + itemId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","31")
                    .content(json("explanation","I lost this last week at the cafeteria.")))
                   .andExpect(status().isCreated());
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // DEF-03  Blank item names were accepted
    // ════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("DEF-03 regression — blank item names must be rejected")
    class Def03BlankItemNameGuard {

        /**
         * RT-05  Retest of the original failure.
         * Before the fix, a blank name slipped through validation.
         * After the fix POST /api/items with blank name returns 400.
         */
        @Test
        @DisplayName("RT-05 | retest DEF-03 | blank item name is still rejected with 400")
        void rt05_blankItemName_isStillRejected() throws Exception {
            mockMvc.perform(post("/api/items")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","10")
                    .content(itemJson("","Electronics",
                                      "Some description","Library","2026-11-10","FOUND")))
                   .andExpect(status().isBadRequest());
        }

        /**
         * RT-06  Side-effect check: a valid non-blank name must still be accepted
         *        after the blank-name guard was introduced.
         */
        @Test
        @DisplayName("RT-06 | side-effect check | valid item name still accepted after DEF-03 fix")
        void rt06_validItemName_isStillAccepted() throws Exception {
            mockMvc.perform(post("/api/items")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-Id","10")
                    .content(itemJson("Wireless Mouse","Electronics",
                                      "Black Logitech mouse","Lab 3","2026-11-10","FOUND")))
                   .andExpect(status().isCreated())
                   .andExpect(jsonPath("$.name").value("Wireless Mouse"));
        }

        /**
         * RT-07  Side-effect check: validateItemName via service layer still returns
         *        true for a real name (unit-level confirmation of side-effect absence).
         */
        @Test
        @DisplayName("RT-07 | side-effect check | ItemService.validateItemName still returns true for real name")
        void rt07_itemServiceValidateName_stillReturnsTrueForRealName() {
            ItemService svc = new ItemService();
            assertTrue(svc.validateItemName("Glasses Case"),
                "validateItemName must return true for a valid name after DEF-03 fix.");
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // DEF-04  Student B could modify Student A's report (canModifyReport absent)
    // ════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("DEF-04 regression — ownership check on canModifyReport")
    class Def04OwnershipCheck {

        /**
         * RT-08  Retest of the original failure.
         * Before the fix, canModifyReport returned true for any authenticated user.
         * After the fix it returns false when userId ≠ creatorUserId and role ≠ ADMIN.
         */
        @Test
        @DisplayName("RT-08 | retest DEF-04 | non-owner canModifyReport still returns false")
        void rt08_nonOwnerCanModifyReport_isStillFalse() {
            Item item = new Item();
            item.setItemId(1L);
            item.setCreatorUserId(1L);   // owned by user 1

            User studentB = new User();
            studentB.setUserId(2L);      // different user
            studentB.setRole(User.Role.STUDENT);

            ItemService svc = new ItemService();
            assertFalse(svc.canModifyReport(item, studentB),
                "canModifyReport must return false for a non-owner after DEF-04 fix.");
        }

        /**
         * RT-09  Side-effect check: the owner must still be allowed to modify
         *        their own report.
         */
        @Test
        @DisplayName("RT-09 | side-effect check | owner canModifyReport still returns true")
        void rt09_ownerCanModifyReport_isStillTrue() {
            Item item = new Item();
            item.setItemId(1L);
            item.setCreatorUserId(5L);

            User owner = new User();
            owner.setUserId(5L);
            owner.setRole(User.Role.STUDENT);

            ItemService svc = new ItemService();
            assertTrue(svc.canModifyReport(item, owner),
                "canModifyReport must still return true for the report owner.");
        }

        /**
         * RT-10  Side-effect check: an admin must still be able to modify any report.
         */
        @Test
        @DisplayName("RT-10 | side-effect check | admin canModifyReport still returns true for any item")
        void rt10_adminCanModifyAnyReport_isStillTrue() {
            Item item = new Item();
            item.setItemId(1L);
            item.setCreatorUserId(5L);   // owned by another student

            User admin = new User();
            admin.setUserId(99L);
            admin.setRole(User.Role.ADMIN);

            ItemService svc = new ItemService();
            assertTrue(svc.canModifyReport(item, admin),
                "canModifyReport must still return true for an admin after DEF-04 fix.");
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // Cross-cutting regression — core auth flow must be unaffected by all fixes
    // ════════════════════════════════════════════════════════════════════════

    /**
     * RT-11  Cross-cutting regression: register → login still works end-to-end
     *        after all four fixes have been applied.
     */
    @Test
    @DisplayName("RT-11 | cross-cut | register → login still works after all defect fixes")
    void rt11_registerAndLogin_stillWorkAfterAllFixes() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("studentId","RT011","name","Regress User",
                              "email","regress@auca.ac.rw","password","Regress@2026")))
               .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("email","regress@auca.ac.rw","password","Regress@2026")))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.token").isNotEmpty());
    }

    /**
     * RT-12  Cross-cutting regression: keyword search still returns correct results
     *        after all defect fixes.
     */
    @Test
    @DisplayName("RT-12 | cross-cut | keyword search still returns correct results after all fixes")
    void rt12_keywordSearch_stillCorrectAfterAllFixes() throws Exception {
        // Seed a mouse report and a notebook report
        mockMvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Wireless Mouse","Electronics",
                                  "Black mouse","Lab 3","2026-11-10","FOUND")))
               .andExpect(status().isCreated());
        mockMvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Blue Notebook","Books",
                                  "A5 spiral","Classroom B1","2026-11-10","LOST")))
               .andExpect(status().isCreated());

        // Search for 'mouse' — only the mouse must come back
        mockMvc.perform(get("/api/items/search").param("keyword","mouse"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$[?(@.name == 'Wireless Mouse')]").exists())
               .andExpect(jsonPath("$[?(@.name == 'Blue Notebook')]").doesNotExist());
    }

    // ────────────────────────────────────────────────────────────────────────
    // Helpers
    // ────────────────────────────────────────────────────────────────────────

    /** Seed a single item of the given reportType (owned by user 10). */
    private Long seedItem(String reportType) throws Exception {
        MvcResult r = mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Id","10")
                .content(itemJson("Test Item","Electronics",
                                  "Regression seed item","Library","2026-11-10",
                                  reportType)))
               .andExpect(status().isCreated()).andReturn();
        return objectMapper.readTree(r.getResponse().getContentAsString())
                           .get("itemId").asLong();
    }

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
