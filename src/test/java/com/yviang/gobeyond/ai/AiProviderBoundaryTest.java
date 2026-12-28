package com.yviang.gobeyond.ai;

import com.openai.errors.OpenAIIoException;
import com.yviang.gobeyond.exception.BadRequestException;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Dns;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;

import java.net.InetAddress;
import java.net.Proxy;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiProviderBoundaryTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(2);
    private static final String FIXTURE_KEY = "sample-test-credential";
    private static final String FIXTURE_BASE_URL = "https://provider.example/compatible/v1";
    private static final String COMPLETION = """
            {"id":"unit","object":"chat.completion","created":1,"model":"unit-model",
             "choices":[{"index":0,"message":{"role":"assistant","content":"OK"},"finish_reason":"stop"}]}
            """;
    private static final String STREAM = """
            data: {"id":"unit","object":"chat.completion.chunk","created":1,"model":"unit-model","choices":[{"index":0,"delta":{"role":"assistant","content":"OK"},"finish_reason":"stop"}]}

            data: [DONE]

            """;

    @Test
    void canonicalizesCompatibleHttpsEndpoints() {
        assertEquals("https://api.openai.com/v1", AiEndpoint.parse("HTTPS://API.OPENAI.COM:443/v1/v1/").baseUrl());
        assertEquals(FIXTURE_BASE_URL + "/chat/completions", AiEndpoint.parse(FIXTURE_BASE_URL).completionsUrl().toString());
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1",
                AiEndpoint.parse("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions/").baseUrl());
        assertEquals("https://api.deepseek.com/chat/completions",
                AiEndpoint.parse("https://api.deepseek.com").completionsUrl().toString());
    }

    @Test
    void azureRootKeepsLegacyDeploymentRouting() {
        String base = "https://fixture.openai.azure.com";
        Call.Factory calls = mock(Call.Factory.class);
        when(calls.newCall(any())).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            assertEquals(base + "/openai/deployments/unit-model/chat/completions?api-version=2024-10-21", request.url().toString());
            assertTrue(FIXTURE_KEY.equals(request.header("api-key")));
            return responseCall(request, 200);
        });
        OpenAiChatModel model = modelWith(calls, base);
        assertEquals("OK", model.call(new Prompt("Unit test")).getResult().getOutput().getText());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "http://provider.example/v1", "https://gateway.internal/v1",
            "https://localhost/v1", "https://127.0.0.1/v1", "https://10.1.2.3/v1", "https://[::1]/v1",
            "https://provider.example/v1?optional=true", "https://provider.example/v1#section",
            "https://user@provider.example/v1", "https://provider.example/a/../v1", "https://provider.example:0/v1"})
    void rejectsUnsuitableBaseUrlsBeforeCreatingLiveOrProbeModels(String baseUrl) {
        assertThrows(BadRequestException.class, () -> AiEndpoint.parse(baseUrl));
        DynamicChatClientFactory factory = new DynamicChatClientFactory();
        EffectiveAiConfig config = config(baseUrl);
        assertThrows(BadRequestException.class, () -> factory.getOrCreateChatModel(config));
        assertThrows(BadRequestException.class, () -> factory.createEphemeralChatModel(config, TIMEOUT));
        assertEquals(0, factory.getCacheSize());
    }

    @Test
    void guardedClientUsesValidatedDnsResultsAndDisablesProxiesAndRedirects() throws Exception {
        Dns resolver = mock(Dns.class);
        InetAddress publicAddress = InetAddress.getByAddress(new byte[]{8, 8, 4, 4});
        InetAddress privateAddress = InetAddress.getByAddress(new byte[]{10, 0, 0, 1});
        when(resolver.lookup("provider.example")).thenReturn(List.of(publicAddress), List.of(publicAddress, privateAddress));
        InetAddress benchmarkAddress = InetAddress.getByName("2001:2::43");
        when(resolver.lookup("api.deepseek.com")).thenReturn(List.of(publicAddress, benchmarkAddress));

        OkHttpClient client = AiProviderHttpClient.guardedClient(resolver);
        assertEquals(Proxy.NO_PROXY, client.proxy());
        assertFalse(client.followRedirects());
        assertFalse(client.followSslRedirects());
        assertEquals(List.of(publicAddress), client.dns().lookup("provider.example"));
        assertThrows(UnknownHostException.class, () -> client.dns().lookup("provider.example"));
        assertThrows(UnknownHostException.class, () -> client.dns().lookup("api.deepseek.com"));
        verify(resolver, times(2)).lookup("provider.example");
    }

    @Test
    void syncAndAsyncSdkPathsUseExactlyTheBoundProviderEndpoint() throws Exception {
        Call.Factory calls = mock(Call.Factory.class);
        when(calls.newCall(any())).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            assertEquals(FIXTURE_BASE_URL + "/chat/completions", request.url().toString());
            assertTrue(("Bearer " + FIXTURE_KEY).equals(request.header("Authorization")));
            return responseCall(request, 200);
        });
        OpenAiChatModel model = modelWith(calls);
        Prompt prompt = new Prompt("Unit test");
        assertEquals("OK", model.call(prompt).getResult().getOutput().getText());
        assertEquals("OK", model.stream(prompt).blockFirst(TIMEOUT).getResult().getOutput().getText());
        verify(calls, times(2)).newCall(any());
    }

    @Test
    void discardsRedirectAndErrorDetailsOnBothSdkPaths() throws Exception {
        Call.Factory calls = mock(Call.Factory.class);
        when(calls.newCall(any())).thenAnswer(invocation -> responseCall(invocation.getArgument(0), 307));
        OpenAiChatModel model = modelWith(calls);

        OpenAIIoException failure = assertThrows(OpenAIIoException.class, () -> model.call(new Prompt("Unit test")));
        assertSanitized(failure);
        assertEquals("AI 服务返回 HTTP 307", AiProviderHttpClient.probeFailureMessage(failure));
        CompletionException streamFailure = assertThrows(CompletionException.class,
                () -> model.stream(new Prompt("Unit test")).blockLast(TIMEOUT));
        assertSanitized(assertInstanceOf(OpenAIIoException.class, streamFailure.getCause()));
        verify(calls, times(2)).newCall(any());
    }

    @Test
    void officialDeepSeekFlashUsesNonThinkingModeWithinTheShortOutputBudget() throws Exception {
        Call.Factory calls = mock(Call.Factory.class);
        when(calls.newCall(any())).thenAnswer(invocation -> {
            Request request = invocation.getArgument(0);
            assertEquals("https://api.deepseek.com/chat/completions", request.url().toString());
            Buffer body = new Buffer();
            request.body().writeTo(body);
            var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body.readUtf8());
            assertEquals("deepseek-flash", json.path("model").asText());
            assertEquals(16, json.path("max_tokens").asInt());
            assertEquals("disabled", json.path("thinking").path("type").asText());
            return responseCall(request, 200);
        });
        EffectiveAiConfig config = EffectiveAiConfig.builder()
                .baseUrl("https://api.deepseek.com").apiKey(FIXTURE_KEY).model("deepseek-flash").maxTokens(16).build();
        DynamicChatClientFactory.ModelKey key = DynamicChatClientFactory.ModelKey.from(config);
        OpenAiChatModel model = DynamicChatClientFactory.buildChatModel(key, TIMEOUT,
                new AiProviderHttpClient(key.endpoint().requestUrl(key.model()), calls));

        assertEquals("OK", model.call(new Prompt("Reply OK")).getResult().getOutput().getText());
    }

    @Test
    void distinguishesDnsFailureWithoutExposingResolverDetails() throws Exception {
        Call.Factory calls = mock(Call.Factory.class);
        Call call = mock(Call.class);
        when(calls.newCall(any())).thenReturn(call);
        when(call.execute()).thenThrow(new UnknownHostException(FIXTURE_KEY));
        OpenAiChatModel model = modelWith(calls);

        OpenAIIoException failure = assertThrows(OpenAIIoException.class, () -> model.call(new Prompt("Unit test")));
        assertSanitized(failure);
        assertEquals("无法获得 AI 服务的公网地址，请检查 DNS 或代理设置",
                AiProviderHttpClient.probeFailureMessage(failure));
    }

    private static void assertSanitized(Exception failure) {
        assertEquals("AI 服务请求失败", failure.getMessage());
        assertFalse(failure.toString().contains(FIXTURE_KEY));
    }

    private static OpenAiChatModel modelWith(Call.Factory calls) {
        return modelWith(calls, FIXTURE_BASE_URL);
    }

    private static OpenAiChatModel modelWith(Call.Factory calls, String baseUrl) {
        DynamicChatClientFactory.ModelKey key = DynamicChatClientFactory.ModelKey.from(config(baseUrl));
        return DynamicChatClientFactory.buildChatModel(key, TIMEOUT,
                new AiProviderHttpClient(key.endpoint().requestUrl(key.model()), calls));
    }

    private static EffectiveAiConfig config(String baseUrl) {
        return EffectiveAiConfig.builder().baseUrl(baseUrl).apiKey(FIXTURE_KEY).model("unit-model").build();
    }

    private static Call responseCall(Request request, int status) throws Exception {
        Call call = mock(Call.class);
        when(call.execute()).thenAnswer(invocation -> response(request, status, "application/json", COMPLETION));
        doAnswer(invocation -> {
            Callback callback = invocation.getArgument(0);
            callback.onResponse(call, response(request, status, "text/event-stream", STREAM));
            return null;
        }).when(call).enqueue(any());
        return call;
    }

    private static Response response(Request request, int status, String type, String content) {
        return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .header("Location", "https://redirect.example/v1")
                .body(ResponseBody.create(status == 200 ? content : FIXTURE_KEY, MediaType.get(type))).build();
    }
}
