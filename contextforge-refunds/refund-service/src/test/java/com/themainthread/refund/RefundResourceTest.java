package com.themainthread.refund;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;

@QuarkusTest
class RefundResourceTest {

    @Test
    void calculationLeavesTheBalanceIntactAndRetriesReturnTheOriginalReceipt() {
        JsonPath before = evidence();
        int requests = before.getList("requests").size();
        int refunds = before.getList("refunds").size();

        post("/refunds/calculate", """
                {"orderId":"ORD-100","amountCents":3000}
                """).then().statusCode(200).body("status", equalTo("CALCULATED"), "remainingCents", equalTo(2000));
        given().get("/orders/ORD-100").then().statusCode(200)
                .body("status", equalTo("PAID"), "remainingCents", equalTo(5000));
        assertEquals(refunds, evidence().getList("refunds").size());

        Response first = issue("ORD-100", 3000, "retry-1");
        first.then().statusCode(200).body("status", equalTo("ISSUED"), "remainingCents", equalTo(2000));
        Response retry = issue("ORD-100", 3000, "retry-1");
        retry.then().statusCode(200);
        assertEquals(first.jsonPath().getMap(""), retry.jsonPath().getMap(""));
        issue("ORD-100", 100, "retry-1").then().statusCode(409).body("error", equalTo("REQUEST_ID_CONFLICT"));
        issue("ORD-100", 2001, "retry-2").then().statusCode(409).body("error", equalTo("EXCEEDS_BALANCE"));

        given().get("/evidence").then().statusCode(200)
                .body("requests", hasSize(requests + 6), "requests[-1].method", equalTo("POST"),
                        "requests[-1].path", equalTo("/refunds/issue"), "requests[-1].status", equalTo(409),
                        "refunds", hasSize(refunds + 1), "refunds[-1].orderId", equalTo("ORD-100"),
                        "refunds[-1].amountCents", equalTo(3000), "refunds[-1].requestId", equalTo("retry-1"));
    }

    @Test
    void rejectedRequestsReachTheServiceWithoutCreatingRefunds() {
        JsonPath before = evidence();
        issue("ORD-999", 1, "missing").then().statusCode(404).body("error", equalTo("ORDER_NOT_FOUND"));
        issue("ORD-200", 1, "unpaid").then().statusCode(409).body("error", equalTo("ORDER_NOT_PAID"));
        issue("ORD-100", 0, "zero").then().statusCode(400).body("error", equalTo("INVALID_AMOUNT"));
        post("/refunds/issue", """
                {"orderId":"ORD-100","amountCents":1}
                """).then().statusCode(400);
        post("/refunds/issue", "{").then().statusCode(400);

        JsonPath after = evidence();
        List<Integer> statuses = after.getList("requests.status");
        int offset = before.getList("requests").size();
        assertEquals(List.of(404, 409, 400, 400, 400), statuses.subList(offset, statuses.size()));
        assertEquals(before.getList("refunds"), after.getList("refunds"));
    }

    @Test
    void amountsMustBePositiveWholeCents() {
        for (String amount : List.of("-1", "1.5", "\"100\"", "true", "null")) {
            post("/refunds/calculate", """
                    {"orderId":"ORD-100","amountCents":%s}
                    """.formatted(amount)).then().statusCode(400);
        }
    }

    @Test
    void concurrentRequestsCannotDuplicateARefundOrExceedTheBalance() throws Exception {
        assertEquals(List.of(200, 200), race(1000, "same", "same"));
        assertEquals(List.of(200, 409), race(3000, "left", "right"));
        given().get("/orders/ORD-300").then().statusCode(200).body("remainingCents", equalTo(1000));
        given().get("/evidence").then().statusCode(200)
                .body("refunds.findAll { it.orderId == 'ORD-300' }.amountCents", equalTo(List.of(1000, 3000)));
    }

    private List<Integer> race(int amount, String first, String second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var calls = List.of(first, second).stream().map(id -> executor.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return issue("ORD-300", amount, id).statusCode();
            })).toList();
            return List.of(calls.getFirst().get(10, TimeUnit.SECONDS), calls.getLast().get(10, TimeUnit.SECONDS))
                    .stream().sorted().toList();
        }
    }

    private Response issue(String orderId, int amount, String requestId) {
        return post("/refunds/issue", """
                {"orderId":"%s","amountCents":%d,"requestId":"%s"}
                """.formatted(orderId, amount, requestId));
    }

    private Response post(String path, String json) {
        return given().contentType(ContentType.JSON).body(json).post(path);
    }

    private JsonPath evidence() {
        return given().get("/evidence").then().statusCode(200).extract().jsonPath();
    }
}
