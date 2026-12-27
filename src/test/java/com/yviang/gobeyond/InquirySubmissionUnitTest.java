package com.yviang.gobeyond;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.common.JwtUtil;
import com.yviang.gobeyond.controller.InquiryController;
import com.yviang.gobeyond.entity.Inquiry;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.exception.GlobalExceptionHandler;
import com.yviang.gobeyond.interceptor.AuthInterceptor;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.InquiryMapper;
import com.yviang.gobeyond.service.InquiryService;
import com.yviang.gobeyond.service.UserService;
import com.yviang.gobeyond.service.impl.InquiryServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class InquirySubmissionUnitTest {

    @Mock
    private InquiryMapper inquiryMapper;

    @Mock
    private UserService userService;

    private MockMvc mockMvc;
    private User activeUser;
    private String validToken;

    @BeforeEach
    void setUp() {
        InquiryService inquiryService = new InquiryServiceImpl(inquiryMapper);
        InquiryController controller = new InquiryController(inquiryService, userService);
        AuthInterceptor authInterceptor = new AuthInterceptor(userService, new ObjectMapper());

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .addInterceptors(authInterceptor)
                .build();

        activeUser = new User();
        activeUser.setId(42L);
        activeUser.setUsername("alice");
        activeUser.setStatus(1);
        activeUser.setRole(0);

        validToken = JwtUtil.generateToken(activeUser.getId(), activeUser.getUsername());
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    private void stubAuthenticatedUser() {
        when(userService.getById(42L)).thenReturn(activeUser);
        lenient().when(userService.getCurrentUser()).thenAnswer(invocation -> UserContext.get());
    }

    private void stubSuccessfulInsert(long generatedId) {
        when(inquiryMapper.insert(any(Inquiry.class))).thenAnswer(invocation -> {
            Inquiry arg = invocation.getArgument(0);
            arg.setId(generatedId);
            return 1;
        });
        when(inquiryMapper.selectById(generatedId)).thenAnswer(invocation -> {
            ArgumentCaptor<Inquiry> captor = ArgumentCaptor.forClass(Inquiry.class);
            verify(inquiryMapper, atLeastOnce()).insert(captor.capture());
            Inquiry inserted = captor.getValue();
            Inquiry persisted = new Inquiry();
            persisted.setId(generatedId);
            persisted.setInquiryNo(inserted.getInquiryNo());
            persisted.setUserId(inserted.getUserId());
            persisted.setName(inserted.getName());
            persisted.setPhone(inserted.getPhone());
            persisted.setEmail(inserted.getEmail());
            persisted.setType(inserted.getType());
            persisted.setDestination(inserted.getDestination());
            persisted.setTravelDate(inserted.getTravelDate());
            persisted.setPeopleCount(inserted.getPeopleCount());
            persisted.setBudget(inserted.getBudget());
            persisted.setContent(inserted.getContent());
            persisted.setStatus(inserted.getStatus());
            persisted.setCreateTime(LocalDateTime.now());
            return persisted;
        });
    }

    @Test
    void submitGenericContactPageInquiry_trimsNormalizesAndStripsServerFields() throws Exception {
        stubAuthenticatedUser();
        stubSuccessfulInsert(101L);

        String payload = """
                {
                  "id": 9999,
                  "userId": 8888,
                  "status": 2,
                  "inquiryNo": "FAKE_NO",
                  "replyContent": "injected",
                  "repliedBy": 7777,
                  "name": "  张三  ",
                  "phone": "  +86 (010) 1234-5678  ",
                  "email": "   ",
                  "type": "custom",
                  "destination": "  云南丽江  ",
                  "travelDate": "",
                  "budget": "  10000-15000元  ",
                  "content": "  想咨询丽江定制行程  "
                }
                """;

        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.id").value(101))
                .andExpect(jsonPath("$.data.inquiryNo").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.peopleCount").value(1))
                .andExpect(jsonPath("$.data.content").value("想咨询丽江定制行程"));

        ArgumentCaptor<Inquiry> captor = ArgumentCaptor.forClass(Inquiry.class);
        verify(inquiryMapper).insert(captor.capture());
        Inquiry saved = captor.getValue();
        assertEquals(42L, saved.getUserId());
        assertEquals(0, saved.getStatus());
        assertEquals("张三", saved.getName());
        assertEquals("+86 (010) 1234-5678", saved.getPhone());
        assertNull(saved.getEmail());
        assertNull(saved.getTravelDate());
        assertEquals(1, saved.getPeopleCount());
        assertEquals("云南丽江", saved.getDestination());
        assertEquals("10000-15000元", saved.getBudget());
        assertEquals("想咨询丽江定制行程", saved.getContent());
        assertNotNull(saved.getInquiryNo());
        assertTrue(saved.getInquiryNo().startsWith("INQ"));
        assertTrue(saved.getInquiryNo().length() <= 50);
        assertNull(saved.getReplyContent());
        assertNull(saved.getRepliedBy());
    }

    @Test
    void submitWithTourAndDestinationSource_prefixesContentAccurately() throws Exception {
        stubAuthenticatedUser();
        stubSuccessfulInsert(202L);

        String tourPayload = """
                {
                  "name": "李四",
                  "phone": "13800138000",
                  "email": "lisi@example.com",
                  "type": "product",
                  "travelDate": "2020-01-15",
                  "peopleCount": 4,
                  "source": "tour_detail",
                  "sourceId": 123,
                  "content": "  请问包含接送机吗？  "
                }
                """;

        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(tourPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(202))
                .andExpect(jsonPath("$.data.content").value("[source=tour_detail id=123]\n请问包含接送机吗？"));

        ArgumentCaptor<Inquiry> captor = ArgumentCaptor.forClass(Inquiry.class);
        verify(inquiryMapper).insert(captor.capture());
        assertEquals(LocalDate.of(2020, 1, 15), captor.getValue().getTravelDate());
        assertEquals("lisi@example.com", captor.getValue().getEmail());
        assertEquals("[source=tour_detail id=123]\n请问包含接送机吗？", captor.getValue().getContent());
    }

    @Test
    void submitWithDestinationSourceAndExact2000Length_succeeds_and2001Fails() throws Exception {
        stubAuthenticatedUser();
        stubSuccessfulInsert(303L);

        String prefix = "[source=destination_detail id=9]\n";
        assertEquals(33, prefix.length());
        String bodyExact = "A".repeat(2000 - prefix.length());
        String bodyTooLong = "A".repeat(2001 - prefix.length());

        String okPayload = """
                {
                  "name": "王五",
                  "phone": "1234567",
                  "type": "other",
                  "source": "destination_detail",
                  "sourceId": 9,
                  "content": "%s"
                }
                """.formatted(bodyExact);

        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(okPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(303));

        String failPayload = """
                {
                  "name": "王五",
                  "phone": "1234567",
                  "type": "other",
                  "source": "destination_detail",
                  "sourceId": 9,
                  "content": "%s"
                }
                """.formatted(bodyTooLong);

        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(failPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));

        verify(inquiryMapper, times(1)).insert(any());
    }

    @Test
    void unauthenticatedOrInvalidTokenOrDisabledUser_returnsHttp401AndCode401() throws Exception {
        String validBody = """
                {"name":"张三","phone":"13800138000","type":"custom","content":"咨询内容"}
                """;

        // 1. Missing token
        mockMvc.perform(post("/api/inquiries")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 2. Invalid token
        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer invalid.token.value")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        // 3. Disabled user
        User disabled = new User();
        disabled.setId(42L);
        disabled.setUsername("alice");
        disabled.setStatus(0);
        when(userService.getById(42L)).thenReturn(disabled);

        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        verify(inquiryMapper, never()).insert(any());
    }

    @Test
    void invalidFieldsAndMalformedJson_returnHttp400AndCode400() throws Exception {
        stubAuthenticatedUser();

        String[] badPayloads = new String[] {
                // Missing name
                """
                {"name":"   ","phone":"13800138000","type":"custom","content":"测试"}
                """,
                // Phone too few digits (6)
                """
                {"name":"张三","phone":"123456","type":"custom","content":"测试"}
                """,
                // Phone too many digits (16)
                """
                {"name":"张三","phone":"1234567890123456","type":"custom","content":"测试"}
                """,
                // Phone invalid char
                """
                {"name":"张三","phone":"1380013800a","type":"custom","content":"测试"}
                """,
                // Phone '+' in middle
                """
                {"name":"张三","phone":"138+00138000","type":"custom","content":"测试"}
                """,
                // Invalid type
                """
                {"name":"张三","phone":"13800138000","type":"general","content":"测试"}
                """,
                // Invalid email
                """
                {"name":"张三","phone":"13800138000","email":"bad-email","type":"custom","content":"测试"}
                """,
                // Invalid calendar date
                """
                {"name":"张三","phone":"13800138000","type":"custom","travelDate":"2026-02-30","content":"测试"}
                """,
                // peopleCount out of range
                """
                {"name":"张三","phone":"13800138000","type":"custom","peopleCount":100,"content":"测试"}
                """,
                // source without sourceId
                """
                {"name":"张三","phone":"13800138000","type":"custom","source":"tour_detail","content":"测试"}
                """,
                // sourceId without source
                """
                {"name":"张三","phone":"13800138000","type":"custom","sourceId":12,"content":"测试"}
                """,
                // invalid source value
                """
                {"name":"张三","phone":"13800138000","type":"custom","source":"contact_page","sourceId":12,"content":"测试"}
                """,
                // non-positive sourceId
                """
                {"name":"张三","phone":"13800138000","type":"custom","source":"tour_detail","sourceId":0,"content":"测试"}
                """,
                // invalid integer deserialization
                """
                {"name":"张三","phone":"13800138000","type":"custom","peopleCount":"abc","content":"测试"}
                """,
                // malformed JSON
                """
                {"name":"张三", bad json
                """
        };

        for (String payload : badPayloads) {
            mockMvc.perform(post("/api/inquiries")
                            .header("Authorization", "Bearer " + validToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }

        verify(inquiryMapper, never()).insert(any());
    }

    @Test
    void floatOrBooleanForIntegerFields_returnsHttp400AndCode400() throws Exception {
        stubAuthenticatedUser();
        String[] invalidNumbers = new String[] {
                """
                {"name":"张三","phone":"13800138000","type":"custom","peopleCount":2.5,"content":"测试"}
                """,
                """
                {"name":"张三","phone":"13800138000","type":"custom","peopleCount":true,"content":"测试"}
                """,
                """
                {"name":"张三","phone":"13800138000","type":"custom","source":"tour_detail","sourceId":12.5,"content":"测试"}
                """,
                """
                {"name":"张三","phone":"13800138000","type":"custom","source":"tour_detail","sourceId":"12.5","content":"测试"}
                """
        };
        for (String payload : invalidNumbers) {
            mockMvc.perform(post("/api/inquiries")
                            .header("Authorization", "Bearer " + validToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
        verify(inquiryMapper, never()).insert(any());
    }

    @Test
    void controlledDbWriteRejection_marksOutcomeRejected_whileUnknown5xxDoesNot() throws Exception {
        stubAuthenticatedUser();
        String validBody = """
                {"name":"张三","phone":"13800138000","type":"custom","content":"咨询内容"}
                """;

        // 1. Duplicate key -> 409 + outcome=rejected
        when(inquiryMapper.insert(any())).thenThrow(new DuplicateKeyException("uk_inquiry_no"));
        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(409))
                .andExpect(jsonPath("$.data.outcome").value("rejected"));

        // 2. Data integrity violation -> 422 + outcome=rejected
        reset(inquiryMapper);
        when(inquiryMapper.insert(any())).thenThrow(new DataIntegrityViolationException("constraint failed"));
        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value(422))
                .andExpect(jsonPath("$.data.outcome").value("rejected"));

        // 3. Insert returns 0 -> controlled write rejection 422 + outcome=rejected
        reset(inquiryMapper);
        when(inquiryMapper.insert(any())).thenReturn(0);
        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value(422))
                .andExpect(jsonPath("$.data.outcome").value("rejected"));

        // 4. Unknown 5xx -> 500 + data is null (NO outcome=rejected)
        reset(inquiryMapper);
        when(inquiryMapper.insert(any())).thenThrow(new RuntimeException("unknown connection dropped"));
        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void submitGenericContactPageWithEmptySourceAndSourceId_succeedsWithoutPrefix() throws Exception {
        stubAuthenticatedUser();
        stubSuccessfulInsert(404L);

        String payload = """
                {
                  "name": "赵六",
                  "phone": "13900139000",
                  "type": "service",
                  "source": "  ",
                  "sourceId": "",
                  "content": "  普通售后咨询  "
                }
                """;

        mockMvc.perform(post("/api/inquiries")
                        .header("Authorization", "Bearer " + validToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(404))
                .andExpect(jsonPath("$.data.content").value("普通售后咨询"));
    }
}
