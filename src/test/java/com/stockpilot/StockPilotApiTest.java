package com.stockpilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end API tests on the in-memory H2 profile (no MySQL needed):
 * login, product CRUD, billing with stock decrease, udhaar due,
 * payment reducing due, stock-limit error, and Owner/Staff permissions.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class StockPilotApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private MockHttpSession login(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/login")
                        .param("email", email).param("password", password))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession();
    }

    private JsonNode call(MockHttpSession session, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
                          int expectedStatus) throws Exception {
        String body = mvc.perform(req.session(session))
                .andExpect(status().is(expectedStatus)).andReturn()
                .getResponse().getContentAsString();
        return body.isBlank() ? json.createObjectNode() : json.readTree(body);
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mvc.perform(post("/api/login")
                        .param("email", "owner@stockpilot.local").param("password", "wrong"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void fullBillingAndUdhaarFlow() throws Exception {
        MockHttpSession owner = login("owner@stockpilot.local", "owner123");

        // Add a product: cost 80, selling 100, stock 10.
        JsonNode product = call(owner, post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Test Widget","category":"Test","costPrice":80,
                         "sellingPrice":100,"stockQuantity":10,"lowStockLimit":2}"""), 201);
        long productId = product.get("id").asLong();

        // Add a customer.
        JsonNode customer = call(owner, post("/api/customers").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Test Customer","phone":"9000000000","address":"Test Road"}"""), 201);
        long customerId = customer.get("id").asLong();

        // Bill: 3 widgets, partial payment 100 of 300 -> due 200, stock 10 -> 7.
        JsonNode bill = call(owner, post("/api/bills").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":%d,"items":[{"productId":%d,"quantity":3}],
                         "paymentType":"PARTIAL","paidAmount":100}""".formatted(customerId, productId)), 201);
        assertTrue(bill.get("billNumber").asText().startsWith("SP-"));
        assertEquals(300, bill.get("totalAmount").asInt());
        assertEquals(200, bill.get("dueAmount").asInt());

        JsonNode products = call(owner, get("/api/products").param("search", "Test Widget"), 200);
        assertEquals(7, products.get(0).get("stockQuantity").asInt(), "stock must decrease after billing");

        // Customer due shows 200 on the credit list.
        JsonNode credit = call(owner, get("/api/credit"), 200);
        boolean found = false;
        for (JsonNode row : credit) {
            if (row.get("customerId").asLong() == customerId) {
                assertEquals(200, row.get("totalDue").asInt());
                found = true;
            }
        }
        assertTrue(found, "customer must appear in pending credit list");

        // Pay 150 -> due becomes 50.
        call(owner, post("/api/credit/payments").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":%d,"amount":150,"note":"Cash"}""".formatted(customerId)), 201);
        JsonNode customers = call(owner, get("/api/customers").param("search", "Test Customer"), 200);
        assertEquals(50, customers.get(0).get("totalDue").asInt(), "payment must reduce due");

        // Over-payment is rejected.
        JsonNode error = call(owner, post("/api/credit/payments").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":%d,"amount":999}""".formatted(customerId)), 400);
        assertTrue(error.get("error").asText().contains("more than the pending credit due"));

        // Billing more than stock is rejected and stock stays unchanged (transaction rollback).
        JsonNode stockError = call(owner, post("/api/bills").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":null,"items":[{"productId":%d,"quantity":99}],
                         "paymentType":"CASH"}""".formatted(productId)), 400);
        assertTrue(stockError.get("error").asText().contains("Only 7 left in stock"));
        JsonNode after = call(owner, get("/api/products").param("search", "Test Widget"), 200);
        assertEquals(7, after.get(0).get("stockQuantity").asInt());

        // Udhaar without a customer is rejected.
        call(owner, post("/api/bills").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId":null,"items":[{"productId":%d,"quantity":1}],
                         "paymentType":"UDHAAR"}""".formatted(productId)), 400);

        // Dashboard and report respond with the seeded + test data.
        JsonNode dashboard = call(owner, get("/api/dashboard"), 200);
        assertTrue(dashboard.get("totalProducts").asInt() >= 9);
        assertTrue(dashboard.get("lowStockCount").asInt() >= 1);
        JsonNode report = call(owner, get("/api/reports/sales"), 200);
        assertTrue(report.get("billCount").asInt() >= 3);
        assertTrue(report.get("profit").asDouble() > 0);
    }

    @Test
    void productPhotoUrlCanBeSetAndCleared() throws Exception {
        MockHttpSession owner = login("owner@stockpilot.local", "owner123");
        JsonNode product = call(owner, post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Photo Widget","category":"Test","costPrice":10,
                         "sellingPrice":20,"stockQuantity":5,"lowStockLimit":1,
                         "imageUrl":"https://example.com/widget.jpg"}"""), 201);
        assertEquals("https://example.com/widget.jpg", product.get("imageUrl").asText());
        long id = product.get("id").asLong();

        // Blank imageUrl on update clears the photo (placeholder shows instead).
        JsonNode updated = call(owner, put("/api/products/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Photo Widget","category":"Test","costPrice":10,
                         "sellingPrice":20,"stockQuantity":5,"lowStockLimit":1,
                         "imageUrl":""}"""), 200);
        assertTrue(updated.get("imageUrl").isNull(), "blank photo URL must clear the photo");
    }

    @Test
    void productPhotoUploadFromComputer() throws Exception {
        MockHttpSession owner = login("owner@stockpilot.local", "owner123");
        JsonNode product = call(owner, post("/api/products").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Upload Widget","category":"Test","costPrice":10,
                         "sellingPrice":20,"stockQuantity":5,"lowStockLimit":1}"""), 201);
        long id = product.get("id").asLong();

        // A non-photo file is rejected with a clear English message.
        MockMultipartFile text = new MockMultipartFile("photo", "notes.txt",
                "text/plain", "hello".getBytes());
        String rejected = mvc.perform(multipart("/api/products/" + id + "/photo")
                        .file(text).session(owner))
                .andExpect(status().isBadRequest()).andReturn()
                .getResponse().getContentAsString();
        assertTrue(rejected.contains("Only photo files are allowed"));

        // Uploading a real photo saves it and points imageUrl at /uploads/...
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=");
        MockMultipartFile photo = new MockMultipartFile("photo", "my photo.png", "image/png", png);
        String body = mvc.perform(multipart("/api/products/" + id + "/photo")
                        .file(photo).session(owner))
                .andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        String imageUrl = json.readTree(body).get("imageUrl").asText();
        assertTrue(imageUrl.startsWith("/uploads/products/product-" + id + "-"),
                "uploaded photo URL expected, got: " + imageUrl);
        assertTrue(imageUrl.endsWith(".png"));

        // The saved photo is served back over HTTP.
        mvc.perform(get(imageUrl).session(owner))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG));

        // Staff can also upload (same permission as product create/update).
        MockHttpSession staff = login("staff@stockpilot.local", "staff123");
        MockMultipartFile staffPhoto = new MockMultipartFile("photo", "staff.jpg",
                "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        String staffBody = mvc.perform(multipart("/api/products/" + id + "/photo")
                        .file(staffPhoto).session(staff))
                .andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        String staffUrl = json.readTree(staffBody).get("imageUrl").asText();
        assertTrue(staffUrl.endsWith(".jpg"));

        // Clean up the uploaded test files (old one is auto-deleted on replace).
        java.nio.file.Files.deleteIfExists(java.nio.file.Paths.get("." + staffUrl));
        assertFalse(java.nio.file.Files.exists(java.nio.file.Paths.get("." + imageUrl)),
                "replaced photo file should be removed");
    }

    @Test
    void ownerCreatesStaffAccountAndStaffIsForbidden() throws Exception {
        MockHttpSession owner = login("owner@stockpilot.local", "owner123");

        // Owner creates a Staff account; response must never carry the password.
        JsonNode created = call(owner, post("/api/users").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"New Cashier","email":"Cashier@StockPilot.local",
                         "password":"cashier123"}"""), 201);
        assertEquals("STAFF", created.get("role").asText());
        assertEquals("cashier@stockpilot.local", created.get("email").asText());
        assertFalse(created.has("password"), "password must never be returned");

        // The new Staff login actually works.
        MockHttpSession cashier = login("cashier@stockpilot.local", "cashier123");
        JsonNode me = call(cashier, get("/api/me"), 200);
        assertEquals("STAFF", me.get("role").asText());

        // Duplicate email is rejected with a clear English message.
        JsonNode dup = call(owner, post("/api/users").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Copy","email":"cashier@stockpilot.local",
                         "password":"cashier123"}"""), 400);
        assertTrue(dup.get("error").asText().contains("already exists"));

        // Owner can list users (seeded owner/staff + new cashier).
        JsonNode list = call(owner, get("/api/users"), 200);
        assertTrue(list.size() >= 3);
        for (JsonNode u : list) assertFalse(u.has("password"));

        // Staff cannot list or create accounts.
        call(cashier, get("/api/users"), 403);
        call(cashier, post("/api/users").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name":"Sneaky","email":"sneaky@stockpilot.local",
                         "password":"sneaky123"}"""), 403);
    }

    @Test
    void profilePhotoUploadMeAndRemove() throws Exception {
        MockHttpSession owner = login("owner@stockpilot.local", "owner123");
        byte[] png = java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=");

        // A non-photo file is rejected with a clear English message.
        MockMultipartFile text = new MockMultipartFile("photo", "notes.txt",
                "text/plain", "hello".getBytes());
        String rejected = mvc.perform(multipart("/api/users/me/photo")
                        .file(text).session(owner))
                .andExpect(status().isBadRequest()).andReturn()
                .getResponse().getContentAsString();
        assertTrue(rejected.contains("Only photo files are allowed"));

        // Owner uploads own profile photo; response and /api/me carry it.
        MockMultipartFile photo = new MockMultipartFile("photo", "my face.png", "image/png", png);
        String body = mvc.perform(multipart("/api/users/me/photo")
                        .file(photo).session(owner))
                .andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        String photoUrl = json.readTree(body).get("photoUrl").asText();
        assertTrue(photoUrl.startsWith("/uploads/profiles/user-"),
                "uploaded profile photo URL expected, got: " + photoUrl);
        assertTrue(photoUrl.endsWith(".png"));
        JsonNode me = call(owner, get("/api/me"), 200);
        assertEquals(photoUrl, me.get("photoUrl").asText(), "/api/me must return the photo");

        // The saved photo is served back over HTTP.
        mvc.perform(get(photoUrl).session(owner))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.IMAGE_PNG));

        // Staff can upload their OWN photo too (but still cannot list users).
        MockHttpSession staff = login("staff@stockpilot.local", "staff123");
        MockMultipartFile staffPhoto = new MockMultipartFile("photo", "staff.jpg",
                "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        String staffBody = mvc.perform(multipart("/api/users/me/photo")
                        .file(staffPhoto).session(staff))
                .andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        String staffUrl = json.readTree(staffBody).get("photoUrl").asText();
        assertTrue(staffUrl.startsWith("/uploads/profiles/user-"));
        call(staff, get("/api/users"), 403);

        // Owner list (Staff page) shows photoUrl for accounts that have one.
        JsonNode list = call(owner, get("/api/users"), 200);
        boolean ownerPhotoListed = false;
        for (JsonNode u : list) {
            if (u.get("email").asText().equals("owner@stockpilot.local")) {
                assertEquals(photoUrl, u.get("photoUrl").asText());
                ownerPhotoListed = true;
            }
        }
        assertTrue(ownerPhotoListed);

        // Remove: photoUrl back to null and the file is deleted.
        JsonNode removed = call(owner, delete("/api/users/me/photo"), 200);
        assertTrue(removed.get("photoUrl").isNull(), "remove must clear the photo");
        assertFalse(java.nio.file.Files.exists(java.nio.file.Paths.get("." + photoUrl)),
                "removed profile photo file should be deleted");
        JsonNode meAfter = call(owner, get("/api/me"), 200);
        assertTrue(meAfter.get("photoUrl").isNull());

        // Clean up the staff test photo the same way.
        call(staff, delete("/api/users/me/photo"), 200);
        assertFalse(java.nio.file.Files.exists(java.nio.file.Paths.get("." + staffUrl)));
    }

    @Test
    void staffCannotSeeReportOrDelete() throws Exception {
        MockHttpSession staff = login("staff@stockpilot.local", "staff123");
        call(staff, get("/api/reports/sales"), 403);
        JsonNode products = call(staff, get("/api/products"), 200);
        long anyId = products.get(0).get("id").asLong();
        assertTrue(products.get(0).get("costPrice").isNull(), "staff must not see cost price");
        call(staff, delete("/api/products/" + anyId), 403);
        // But staff CAN see the dashboard and products.
        call(staff, get("/api/dashboard"), 200);
    }
}
