package com.yviang.gobeyond.service.impl;

import com.yviang.gobeyond.dto.InquiryCreateRequest;
import com.yviang.gobeyond.dto.InquiryCreateResponse;
import com.yviang.gobeyond.entity.Inquiry;
import com.yviang.gobeyond.exception.BadRequestException;
import com.yviang.gobeyond.exception.ForbiddenException;
import com.yviang.gobeyond.exception.NotFoundException;
import com.yviang.gobeyond.exception.UnauthorizedException;
import com.yviang.gobeyond.exception.WriteRejectedException;
import com.yviang.gobeyond.mapper.InquiryMapper;
import com.yviang.gobeyond.service.InquiryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 旅游咨询领域服务实现类。
 *
 * <p><b>安全与数据约束</b>：</p>
 * <ul>
 *   <li>咨询提交与查询均强制绑定 {@code userId}，详情接口执行归属权校验防止越权查看；</li>
 *   <li>来源追踪：当附带 {@code source} 与 {@code sourceId} 时，自动拼接规范前缀
 *       {@code [source=tour_detail|destination_detail id=N]\n}，供运营回复与混合推荐隐式画像解析；</li>
 *   <li>落库后回查确认主键与编号已持久化，防止静默写丢。</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class InquiryServiceImpl implements InquiryService {

    private static final int MAX_NAME_LENGTH = 50;
    private static final int MAX_PHONE_LENGTH = 20;
    private static final int MIN_PHONE_DIGITS = 7;
    private static final int MAX_PHONE_DIGITS = 15;
    private static final int MAX_EMAIL_LENGTH = 100;
    private static final int MAX_DESTINATION_LENGTH = 100;
    private static final int MAX_BUDGET_LENGTH = 50;
    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MIN_PEOPLE_COUNT = 1;
    private static final int MAX_PEOPLE_COUNT = 99;
    private static final int DEFAULT_PEOPLE_COUNT = 1;
    private static final int INITIAL_STATUS = 0;

    private static final Set<String> ALLOWED_TYPES = Set.of(
            "product", "custom", "service", "complaint", "other"
    );
    private static final Set<String> ALLOWED_SOURCES = Set.of(
            "tour_detail", "destination_detail"
    );

    private static final Pattern PHONE_CHARSET_PATTERN = Pattern.compile("^\\+?[0-9 ()\\-]+$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$"
    );
    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private static final DateTimeFormatter INQUIRY_NO_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final char[] HEX_CHARS = "0123456789ABCDEF".toCharArray();
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final InquiryMapper inquiryMapper;

    /**
     * 校验并持久化用户咨询单，自动生成唯一咨询编号及规范来源前缀。
     *
     * @param request 咨询提交请求体
     * @param userId  当前登录用户ID
     * @return 落库回查后的咨询回执对象
     * @throws UnauthorizedException 未登录时抛出
     * @throws BadRequestException   姓名、电话、类型、邮箱、出行日期、来源或内容不合法时抛出
     * @throws WriteRejectedException 数据库插入或回查失败时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public InquiryCreateResponse submitInquiry(InquiryCreateRequest request, Long userId) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        if (request == null) {
            throw new BadRequestException("请求体不能为空");
        }

        String name = validateName(request.getName());
        String phone = validatePhone(request.getPhone());
        String type = validateType(request.getType());
        String email = validateEmail(request.getEmail());
        String destination = validateOptionalText(request.getDestination(), MAX_DESTINATION_LENGTH, "意向目的地");
        LocalDate travelDate = validateTravelDate(request.getTravelDate());
        Integer peopleCount = validatePeopleCount(request.getPeopleCount());
        String budget = validateOptionalText(request.getBudget(), MAX_BUDGET_LENGTH, "预算范围");
        String sourcePrefix = buildSourcePrefix(request.getSource(), request.getSourceId());
        String content = validateAndNormalizeContent(request.getContent(), sourcePrefix);

        Inquiry inquiry = new Inquiry();
        inquiry.setInquiryNo(generateInquiryNo());
        inquiry.setUserId(userId);
        inquiry.setName(name);
        inquiry.setPhone(phone);
        inquiry.setEmail(email);
        inquiry.setType(type);
        inquiry.setDestination(destination);
        inquiry.setTravelDate(travelDate);
        inquiry.setPeopleCount(peopleCount);
        inquiry.setBudget(budget);
        inquiry.setContent(content);
        inquiry.setStatus(INITIAL_STATUS);

        int inserted = inquiryMapper.insert(inquiry);
        if (inserted <= 0 || inquiry.getId() == null) {
            throw new WriteRejectedException("咨询提交未被保存，请稍后重试");
        }

        // 写后回查，确保数据库触发的默认值与生成主键完整可见
        Inquiry persisted = inquiryMapper.selectById(inquiry.getId());
        if (persisted == null || persisted.getId() == null || persisted.getInquiryNo() == null) {
            throw new WriteRejectedException("咨询提交未被保存，请稍后重试");
        }
        return InquiryCreateResponse.from(persisted);
    }

    /**
     * 查询当前登录用户的全部咨询记录（按创建时间倒序）。
     *
     * @param userId 当前登录用户ID
     * @return 咨询响应列表
     * @throws UnauthorizedException 未登录时抛出
     */
    @Override
    public List<InquiryCreateResponse> getMyInquiries(Long userId) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        List<Inquiry> inquiries = inquiryMapper.selectByUserId(userId);
        if (inquiries == null || inquiries.isEmpty()) {
            return Collections.emptyList();
        }
        return inquiries.stream()
                .map(InquiryCreateResponse::from)
                .collect(Collectors.toList());
    }

    /**
     * 查询单条咨询详情并强制校验用户归属权。
     *
     * @param inquiryId 咨询ID
     * @param userId    当前登录用户ID
     * @return 咨询详情
     * @throws UnauthorizedException 未登录时抛出
     * @throws NotFoundException     咨询记录不存在时抛出
     * @throws ForbiddenException    咨询记录不属于当前用户时抛出
     */
    @Override
    public InquiryCreateResponse getInquiryDetailForUser(Long inquiryId, Long userId) {
        if (userId == null) {
            throw new UnauthorizedException("请先登录");
        }
        Inquiry inquiry = inquiryMapper.selectById(inquiryId);
        if (inquiry == null) {
            throw new NotFoundException("咨询记录不存在");
        }
        if (inquiry.getUserId() == null || !userId.equals(inquiry.getUserId())) {
            throw new ForbiddenException("无权限查看该咨询记录");
        }
        return InquiryCreateResponse.from(inquiry);
    }

    private String validateName(String rawName) {
        String name = trimToNull(rawName);
        if (name == null) {
            throw new BadRequestException("咨询人姓名不能为空");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new BadRequestException("咨询人姓名长度不能超过50个字符");
        }
        return name;
    }

    private String validatePhone(String rawPhone) {
        String phone = trimToNull(rawPhone);
        if (phone == null) {
            throw new BadRequestException("联系电话不能为空");
        }
        if (phone.length() > MAX_PHONE_LENGTH) {
            throw new BadRequestException("联系电话长度不能超过20个字符");
        }
        if (!PHONE_CHARSET_PATTERN.matcher(phone).matches()) {
            throw new BadRequestException("联系电话包含非法字符，仅允许开头可选+、数字、空格、圆括号和短横线");
        }
        int digitCount = 0;
        for (int i = 0; i < phone.length(); i++) {
            char c = phone.charAt(i);
            if (c >= '0' && c <= '9') {
                digitCount++;
            }
        }
        if (digitCount < MIN_PHONE_DIGITS || digitCount > MAX_PHONE_DIGITS) {
            throw new BadRequestException("联系电话中的数字总个数必须在7-15位之间");
        }
        return phone;
    }

    private String validateType(String rawType) {
        String type = trimToNull(rawType);
        if (type == null) {
            throw new BadRequestException("咨询类型不能为空");
        }
        if (!ALLOWED_TYPES.contains(type)) {
            throw new BadRequestException("咨询类型不合法，仅支持 product/custom/service/complaint/other");
        }
        return type;
    }

    private String validateEmail(String rawEmail) {
        String email = trimToNull(rawEmail);
        if (email == null) {
            return null;
        }
        if (email.length() > MAX_EMAIL_LENGTH) {
            throw new BadRequestException("邮箱长度不能超过100个字符");
        }
        String localPart = email.contains("@") ? email.substring(0, email.indexOf('@')) : "";
        if (!EMAIL_PATTERN.matcher(email).matches()
                || localPart.startsWith(".")
                || localPart.endsWith(".")
                || localPart.contains("..")) {
            throw new BadRequestException("邮箱格式不正确");
        }
        return email;
    }

    private String validateOptionalText(String raw, int maxLength, String fieldLabel) {
        String value = trimToNull(raw);
        if (value == null) {
            return null;
        }
        if (value.length() > maxLength) {
            throw new BadRequestException(fieldLabel + "长度不能超过" + maxLength + "个字符");
        }
        return value;
    }

    private LocalDate validateTravelDate(String rawDate) {
        String dateText = trimToNull(rawDate);
        if (dateText == null) {
            return null;
        }
        if (!ISO_DATE_PATTERN.matcher(dateText).matches()) {
            throw new BadRequestException("计划出行日期格式不正确，应为 YYYY-MM-DD");
        }
        try {
            return LocalDate.parse(dateText);
        } catch (DateTimeParseException ex) {
            throw new BadRequestException("计划出行日期不是合法日期，应为 YYYY-MM-DD");
        }
    }

    private Integer validatePeopleCount(Integer peopleCount) {
        if (peopleCount == null) {
            return DEFAULT_PEOPLE_COUNT;
        }
        if (peopleCount < MIN_PEOPLE_COUNT || peopleCount > MAX_PEOPLE_COUNT) {
            throw new BadRequestException("出行人数必须在1-99之间");
        }
        return peopleCount;
    }

    /**
     * 构造标准化来源追踪前缀，要求 {@code source} 与 {@code sourceId} 成对出现。
     */
    private String buildSourcePrefix(String rawSource, Long sourceId) {
        String source = trimToNull(rawSource);
        if (source == null && sourceId == null) {
            return null;
        }
        if (source == null || sourceId == null) {
            throw new BadRequestException("source 与 sourceId 必须同时提供或同时省略");
        }
        if (!ALLOWED_SOURCES.contains(source)) {
            throw new BadRequestException("来源类型不合法，仅支持 tour_detail 或 destination_detail");
        }
        if (sourceId <= 0) {
            throw new BadRequestException("sourceId 必须为正整数");
        }
        return "[source=" + source + " id=" + sourceId + "]\n";
    }

    private String validateAndNormalizeContent(String rawContent, String sourcePrefix) {
        String content = trimToNull(rawContent);
        if (content == null) {
            throw new BadRequestException("咨询内容不能为空");
        }
        String normalized = (sourcePrefix != null) ? (sourcePrefix + content) : content;
        if (normalized.length() > MAX_CONTENT_LENGTH) {
            throw new BadRequestException("咨询内容（含来源前缀）长度不能超过2000个字符");
        }
        return normalized;
    }

    /**
     * 生成高熵唯一咨询编号（{@code INQ} + 17位毫秒时间戳 + 10位安全随机十六进制）。
     */
    private String generateInquiryNo() {
        byte[] randomBytes = new byte[5];
        SECURE_RANDOM.nextBytes(randomBytes);
        char[] hexSuffix = new char[randomBytes.length * 2];
        for (int i = 0; i < randomBytes.length; i++) {
            int v = randomBytes[i] & 0xFF;
            hexSuffix[i * 2] = HEX_CHARS[v >>> 4];
            hexSuffix[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return "INQ" + LocalDateTime.now().format(INQUIRY_NO_TIME_FORMAT) + new String(hexSuffix);
    }

    private String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
