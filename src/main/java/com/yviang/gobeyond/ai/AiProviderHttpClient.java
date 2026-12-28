package com.yviang.gobeyond.ai;

import com.openai.core.RequestOptions;
import com.openai.core.http.Headers;
import com.openai.core.http.HttpClient;
import com.openai.core.http.HttpMethod;
import com.openai.core.http.HttpRequest;
import com.openai.core.http.HttpRequestBody;
import com.openai.core.http.HttpResponse;
import com.openai.errors.OpenAIIoException;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Dns;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.BufferedSink;

import java.io.IOException;
import java.io.InputStream;
import java.net.Proxy;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/** OpenAI SDK adapter that shares the same outbound policy for both client methods. */
final class AiProviderHttpClient implements HttpClient {

    private static final OkHttpClient HTTP_CLIENT = guardedClient(Dns.SYSTEM);
    private final HttpUrl completionsUrl;
    private final Call.Factory calls;

    AiProviderHttpClient(HttpUrl completionsUrl, Duration timeout) {
        this(completionsUrl, HTTP_CLIENT.newBuilder().callTimeout(timeout).connectTimeout(timeout)
                .readTimeout(timeout).writeTimeout(timeout).build());
    }

    AiProviderHttpClient(HttpUrl completionsUrl, Call.Factory calls) {
        this.completionsUrl = completionsUrl;
        this.calls = calls;
    }

    static OkHttpClient guardedClient(Dns resolver) {
        return new OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .dns(host -> AiEndpoint.resolvePublicAddresses(resolver, host))
                .followRedirects(false)
                .followSslRedirects(false)
                .build();
    }

    @Override
    public HttpResponse execute(HttpRequest request, RequestOptions options) {
        HttpRequestBody body = request.body();
        try {
            return readResponse(newCall(request, body).execute());
        } catch (IOException | RuntimeException ex) {
            throw failedRequest();
        } finally {
            closeBody(body);
        }
    }

    @Override
    public CompletableFuture<HttpResponse> executeAsync(HttpRequest request, RequestOptions options) {
        CompletableFuture<HttpResponse> result = new CompletableFuture<>();
        HttpRequestBody body = request.body();
        try {
            Call call = newCall(request, body);
            result.whenComplete((response, error) -> {
                if (result.isCancelled()) {
                    call.cancel();
                }
            });
            call.enqueue(new Callback() {
                @Override
                public void onFailure(Call failedCall, IOException ex) {
                    closeBody(body);
                    result.completeExceptionally(failedRequest());
                }

                @Override
                public void onResponse(Call completedCall, Response response) {
                    closeBody(body);
                    try {
                        HttpResponse sdkResponse = readResponse(response);
                        if (!result.complete(sdkResponse)) {
                            sdkResponse.close();
                        }
                    } catch (RuntimeException ex) {
                        closeResponse(response);
                        result.completeExceptionally(failedRequest());
                    }
                }
            });
        } catch (RuntimeException ex) {
            closeBody(body);
            result.completeExceptionally(failedRequest());
        }
        return result;
    }

    private static void closeBody(HttpRequestBody body) {
        if (body != null) {
            try {
                body.close();
            } catch (RuntimeException ignored) {
                // Preserve the request outcome if cleanup fails.
            }
        }
    }

    private Call newCall(HttpRequest request, HttpRequestBody body) {
        if (request.method() != HttpMethod.POST || body == null
                || !completionsUrl.equals(HttpUrl.parse(request.url()))) {
            throw failedRequest();
        }

        Request.Builder builder = new Request.Builder().url(completionsUrl).post(new RequestBody() {
            @Override
            public MediaType contentType() {
                return MediaType.parse(body.contentType());
            }

            @Override
            public long contentLength() {
                return body.contentLength();
            }

            @Override
            public boolean isOneShot() {
                return !body.repeatable();
            }

            @Override
            public void writeTo(BufferedSink sink) {
                body.writeTo(sink.outputStream());
            }
        });
        request.headers().asMap().forEach((name, values) -> values.forEach(value -> builder.addHeader(name, value)));
        return calls.newCall(builder.build());
    }

    private static HttpResponse readResponse(Response response) {
        ResponseBody body = response.body();
        if (!response.isSuccessful() || body == null) {
            closeResponse(response);
            throw failedRequest();
        }
        Headers headers = Headers.builder().putAll(response.headers().toMultimap()).build();
        return new HttpResponse() {
            @Override
            public int statusCode() {
                return response.code();
            }

            @Override
            public Headers headers() {
                return headers;
            }

            @Override
            public InputStream body() {
                return body.byteStream();
            }

            @Override
            public void close() {
                body.close();
            }
        };
    }

    private static void closeResponse(Response response) {
        if (response.body() != null) {
            response.close();
        }
    }

    private static OpenAIIoException failedRequest() {
        return new OpenAIIoException("AI 服务请求失败");
    }

    @Override
    public void close() {
        // The connection pool and dispatcher are shared across model instances.
    }
}
