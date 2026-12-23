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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.net.http.HttpResponse.BodySubscribers;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.zip.GZIPOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Posts a gzip-compressed check-in to Jupiter's getlatest endpoint. The request timeout bounds the whole exchange, body included; only a 200 body is read, any
 * other body is discarded. The JDK client uses the default SSLContext and proxy selector, so the JVM-wide HttpsURLConnection overrides of
 * TransportManagerFactory do not apply here.
 */
public class UpdateCheckClient {
    private static final Logger log = LoggerFactory.getLogger(UpdateCheckClient.class);
    private static final int HTTP_OK = 200;
    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public UpdateCheckClient(Duration connectTimeout, Duration requestTimeout) {
        this.httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).followRedirects(HttpClient.Redirect.NORMAL).build();
        this.requestTimeout = requestTimeout;
    }

    public Optional<CheckInAnswerLatestRelease> postCheckIn(URI uri, CheckInRequest checkIn) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(requestTimeout).header("Content-Type", "application/json; charset=UTF-8")
                .header("Content-Encoding", "gzip").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(gzip(checkIn.toJson()))).build();
        HttpResponse<byte[]> response = send(request);
        if (response.statusCode() != HTTP_OK) {
            log.debug("Check for updates at {} returned HTTP response code {}", uri, response.statusCode());
            return Optional.empty();
        }
        return CheckInAnswerLatestRelease.parse(response.body());
    }

    static byte[] gzip(String json) throws IOException {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (GZIPOutputStream gzipStream = new GZIPOutputStream(compressed)) {
            gzipStream.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return compressed.toByteArray();
    }

    private HttpResponse<byte[]> send(HttpRequest request) throws IOException, InterruptedException {
        BodyHandler<byte[]> bodyOnlyWhenOk = responseInfo -> responseInfo.statusCode() == HTTP_OK ? BodySubscribers.ofByteArray()
                : BodySubscribers.replacing(null);
        CompletableFuture<HttpResponse<byte[]>> future = httpClient.sendAsync(request, bodyOnlyWhenOk);
        try {
            return future.get(requestTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new HttpTimeoutException("No complete answer from " + request.uri() + " within " + requestTimeout);
        } catch (InterruptedException e) {
            future.cancel(true);
            throw e;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException ioException) {
                throw ioException;
            }
            throw new IOException(e.getCause());
        }
    }
}
