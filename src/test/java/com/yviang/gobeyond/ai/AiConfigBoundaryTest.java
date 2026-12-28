package com.yviang.gobeyond.ai;

import com.yviang.gobeyond.ai.dto.AiConfigTestResponse;
import com.yviang.gobeyond.ai.dto.AiConfigUpdateRequest;
import com.yviang.gobeyond.entity.AiModelConfig;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.mapper.AiModelConfigMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class AiConfigBoundaryTest {

    private static final String OLD_BASE = "https://old-provider.example/v1";
    private static final String NEW_BASE = "https://new-provider.example/v1";
    private static final String OLD_KEY = "old-test-credential";
    private static final String NEW_KEY = "new-test-credential";
    private static final String DEFAULT_KEY = "default-test-credential";

    @Mock
    private AiModelConfigMapper mapper;
    @Mock
    private DynamicChatClientFactory factory;

    private AiProperties defaults;
    private AiConfigService service;
    private AiModelConfig stored;

    @BeforeEach
    void setUp() {
        defaults = new AiProperties();
        service = new AiConfigService(defaults, mapper, factory);
        stored = new AiModelConfig();
        stored.setApiKey(OLD_KEY);
        stored.setBaseUrl(OLD_BASE);
    }

    @Test
    void addressChangeRequiresDistinctKeyForBothPersistenceAndProbe() {
        when(mapper.selectByConfigKey("default")).thenReturn(stored);
        for (String supplied : List.of("", "****", OLD_KEY)) {
            AiConfigUpdateRequest request = change(NEW_BASE, supplied);
            assertThrows(BadRequestException.class, () -> service.updateConfig(request));
            AiConfigTestResponse probe = service.testConnection(request);
            assertFalse(probe.isOk());
            assertTrue(probe.getMessage().contains("新地址"));
        }
        verify(mapper, never()).upsert(any());
        verifyNoInteractions(factory);
    }

    @Test
    void equivalentAddressKeepsExistingKeyAndValidAddressChangeStoresItsOwnPair() {
        when(mapper.selectByConfigKey("default")).thenAnswer(invocation -> stored);
        when(mapper.upsert(any())).thenAnswer(invocation -> {
            stored = invocation.getArgument(0);
            return 1;
        });

        service.updateConfig(change("HTTPS://OLD-PROVIDER.EXAMPLE:443/v1/chat/completions/", ""));
        assertEquals(OLD_BASE, stored.getBaseUrl());
        assertTrue(OLD_KEY.equals(stored.getApiKey()));

        assertEquals("****", service.updateConfig(change(NEW_BASE, NEW_KEY)).getApiKeyMasked());
        EffectiveAiConfig active = service.getEffectiveConfig();
        assertEquals(NEW_BASE, active.getBaseUrl());
        assertTrue(NEW_KEY.equals(active.getApiKey()));
        assertFalse(active.toString().contains(NEW_KEY));
    }

    @Test
    void probeIsTemporaryAndReturnsNeitherModelBodyNorExceptionDetails(CapturedOutput output) {
        when(mapper.selectByConfigKey("default")).thenReturn(stored);
        OpenAiChatModel model = mock(OpenAiChatModel.class);
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("unit-model").build());
        when(model.call(any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(NEW_KEY)))))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(" ")))))
                .thenThrow(new IllegalStateException(NEW_KEY));
        when(factory.createEphemeralChatModel(any(), any())).thenReturn(model);
        AiConfigUpdateRequest request = change(NEW_BASE, NEW_KEY);

        assertEquals("连接成功", service.testConnection(request).getMessage());
        AiConfigTestResponse empty = service.testConnection(request);
        assertFalse(empty.isOk());
        assertEquals("AI 服务已响应，但未生成可用的文本", empty.getMessage());
        AiConfigTestResponse failure = service.testConnection(request);
        assertFalse(failure.isOk());
        assertFalse(failure.toString().contains(NEW_KEY));
        assertFalse(output.getAll().contains(NEW_KEY));

        ArgumentCaptor<EffectiveAiConfig> sent = ArgumentCaptor.forClass(EffectiveAiConfig.class);
        verify(factory, times(3)).createEphemeralChatModel(sent.capture(), any());
        assertTrue(sent.getAllValues().stream().allMatch(probe -> NEW_BASE.equals(probe.getBaseUrl())
                && NEW_KEY.equals(probe.getApiKey())));
        verify(mapper, never()).upsert(any());
        verify(factory, never()).invalidateCache();
    }

    @Test
    void storedCredentialWithMissingAddressIsNeverBorrowedByDefaults() {
        stored.setBaseUrl(null);
        defaults.setApiKey(DEFAULT_KEY);
        when(mapper.selectByConfigKey("default")).thenReturn(stored);
        assertEquals("", service.getEffectiveConfig().getBaseUrl());
        assertFalse(service.testConnection(null).isOk());
        assertThrows(BadRequestException.class, () -> service.updateConfig(change(defaults.getBaseUrl(), "")));
        verifyNoInteractions(factory);
    }

    @Test
    void resetValidatesDefaultsBeforeDiscardingTheStoredOverride() {
        String defaultBase = defaults.getBaseUrl();
        defaults.setApiKey(DEFAULT_KEY);
        defaults.setBaseUrl("http://default-provider.example");
        assertThrows(BadRequestException.class, service::resetConfig);
        verifyNoInteractions(mapper, factory);

        defaults.setBaseUrl(defaultBase);
        assertEquals(defaultBase, service.resetConfig().getBaseUrl());
        verify(mapper).deleteByConfigKey("default");
        verify(factory).invalidateCache();
        EffectiveAiConfig active = service.getEffectiveConfig();
        assertEquals(defaultBase, active.getBaseUrl());
        assertTrue(DEFAULT_KEY.equals(active.getApiKey()));
    }

    @Test
    void storageExceptionDoesNotExposeCredentialOrFallThroughToClient(CapturedOutput output) {
        doThrow(new IllegalStateException(NEW_KEY)).when(mapper).upsert(any());
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> service.updateConfig(change(NEW_BASE, NEW_KEY)));
        assertFalse(failure.toString().contains(NEW_KEY));
        assertFalse(output.getAll().contains(NEW_KEY));
        verifyNoInteractions(factory);
    }

    private static AiConfigUpdateRequest change(String baseUrl, String key) {
        AiConfigUpdateRequest request = new AiConfigUpdateRequest();
        request.setBaseUrl(baseUrl);
        request.setApiKey(key);
        return request;
    }
}
