/**
 * Licensed to JumpMind Inc under one or more contributor
 * license agreements.  See the NOTICE file distributed
 * with this work for additional information regarding
 * copyright ownership.  JumpMind Inc licenses this file
 * to you under the GNU Affero General Public License, version 3.0 (AGPLv3)
 * (the "License"); you may not use this file except in compliance
 * with the License.
 *
 * You should have received a copy of the GNU Affero General Public License,
 * version 3.0 (AGPLv3) along with this library; if not, see
 * <http://www.gnu.org/licenses/>.
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.jumpmind.symmetric.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class UpdateCheckClientTest {
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(300);
    private static final Duration RESPONSIVE_SERVER_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration HANG_GUARD = Duration.ofSeconds(3);
    private static final String UPDATE_PATH = "/api/public/v1/getlatest/symmetricds/community";
    private static final CheckInRequest CHECK_IN = CheckInRequest.of("host-1", "abc", "community", "3.19.0", "-05:00");
    private final CountDownLatch releaseStalledHandler = new CountDownLatch(1);
    private HttpServer httpServer;
    private URI updateUri;
    private String receivedBody;
    private String receivedContentType;
    private String receivedContentEncoding;

    @AfterEach
    void tearDown() {
        releaseStalledHandler.countDown();
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    @Test
    void testPostCheckInTimesOutWhenServerNeverResponds() throws IOException {
        UpdateCheckClient client = new UpdateCheckClient(RESPONSIVE_SERVER_TIMEOUT, SHORT_TIMEOUT);
        try (ServerSocket silentServer = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            URI uri = URI.create("http://127.0.0.1:" + silentServer.getLocalPort() + UPDATE_PATH);
            assertTimeoutPreemptively(HANG_GUARD, () -> assertThrows(HttpTimeoutException.class, () -> client.postCheckIn(uri, CHECK_IN)));
        }
    }

    @Test
    void testPostCheckInTimesOutWhenServerStallsTheBody() throws IOException {
        UpdateCheckClient client = new UpdateCheckClient(RESPONSIVE_SERVER_TIMEOUT, SHORT_TIMEOUT);
        startServer(exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, 100);
            awaitRelease();
        });
        assertTimeoutPreemptively(HANG_GUARD, () -> assertThrows(HttpTimeoutException.class, () -> client.postCheckIn(updateUri, CHECK_IN)));
    }

    @Test
    void testPostCheckInSendsJsonAndParsesTheAnswer() throws IOException, InterruptedException {
        startServer(200, "{\"version\":\"3.19.5\",\"link\":\"https://example.com/download\",\"name\":\"x.jar\",\"sizeBytes\":10}");
        CheckInAnswerLatestRelease answer = newClient().postCheckIn(updateUri, CHECK_IN).orElseThrow();
        assertEquals("3.19.5", answer.getVersion());
        assertEquals(Optional.of("https://example.com/download"), answer.getLink());
        assertEquals(CHECK_IN.toJson(), receivedBody);
        assertEquals("application/json; charset=UTF-8", receivedContentType);
        assertEquals("gzip", receivedContentEncoding);
    }

    @Test
    void testGzipRoundTripsUtf8() throws IOException {
        String json = "{\"holder\":\"Société Générale\"}";
        assertEquals(json, gunzip(UpdateCheckClient.gzip(json)));
    }

    @Test
    void testPostCheckInIgnoresBodyOnNonOkResponse() throws IOException, InterruptedException {
        startServer(503, "{\"version\":\"9.9.9\",\"link\":\"https://example.com/error\"}");
        assertFalse(newClient().postCheckIn(updateUri, CHECK_IN).isPresent());
    }

    @Test
    void testPostCheckInFollowsRedirect() throws IOException, InterruptedException {
        startServer(200, "{\"version\":\"3.19.6\",\"link\":\"https://example.com/d\"}");
        httpServer.createContext("/old", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("Location", UPDATE_PATH);
            exchange.sendResponseHeaders(307, -1);
            exchange.close();
        });
        CheckInAnswerLatestRelease answer = newClient().postCheckIn(updateUri.resolve("/old"), CHECK_IN).orElseThrow();
        assertEquals("3.19.6", answer.getVersion());
        assertEquals(CHECK_IN.toJson(), receivedBody);
    }

    @Test
    void testPostCheckInDecodesResponseAsUtf8() throws IOException, InterruptedException {
        startServer(200, "{\"version\":\"3.18.7\",\"link\":\"https://example.com/déjà\"}");
        assertEquals(Optional.of("https://example.com/déjà"), newClient().postCheckIn(updateUri, CHECK_IN).orElseThrow().getLink());
    }

    private UpdateCheckClient newClient() {
        return new UpdateCheckClient(RESPONSIVE_SERVER_TIMEOUT, RESPONSIVE_SERVER_TIMEOUT);
    }

    private void awaitRelease() {
        try {
            releaseStalledHandler.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void startServer(int responseCode, String body) throws IOException {
        startServer(exchange -> {
            receivedContentType = exchange.getRequestHeaders().getFirst("Content-Type");
            receivedContentEncoding = exchange.getRequestHeaders().getFirst("Content-Encoding");
            receivedBody = gunzip(exchange.getRequestBody().readAllBytes());
            byte[] responseBytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(responseCode, responseBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(responseBytes);
            }
        });
    }

    private void startServer(ExchangeHandler handler) throws IOException {
        httpServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        httpServer.createContext(UPDATE_PATH, handler::handle);
        httpServer.setExecutor(Executors.newCachedThreadPool());
        httpServer.start();
        updateUri = URI.create("http://127.0.0.1:" + httpServer.getAddress().getPort() + UPDATE_PATH);
    }

    static String gunzip(byte[] compressed) throws IOException {
        try (GZIPInputStream gzipStream = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
            return new String(gzipStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
