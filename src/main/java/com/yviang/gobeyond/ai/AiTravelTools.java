package com.yviang.gobeyond.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yviang.gobeyond.ai.dto.AiCard;
import com.yviang.gobeyond.dto.InquiryCreateResponse;
import com.yviang.gobeyond.dto.PageResult;
import com.yviang.gobeyond.dto.TourQueryRequest;
import com.yviang.gobeyond.entity.Destination;
import com.yviang.gobeyond.entity.Itinerary;
import com.yviang.gobeyond.entity.Order;
import com.yviang.gobeyond.entity.Tag;
import com.yviang.gobeyond.entity.Tour;
import com.yviang.gobeyond.entity.User;
import com.yviang.gobeyond.interceptor.UserContext;
import com.yviang.gobeyond.mapper.DestinationMapper;
import com.yviang.gobeyond.mapper.ItineraryMapper;
import com.yviang.gobeyond.mapper.TourMapper;
import com.yviang.gobeyond.recommend.RecommendationService;
import com.yviang.gobeyond.recommend.dto.PersonalizedRecommendationResponse;
import com.yviang.gobeyond.recommend.dto.RecommendQuery;
import com.yviang.gobeyond.recommend.dto.RecommendedTourVO;
import com.yviang.gobeyond.recommend.dto.UserProfileSummaryVO;
import com.yviang.gobeyond.service.DestinationService;
import com.yviang.gobeyond.service.InquiryService;
import com.yviang.gobeyond.service.OrderService;
import com.yviang.gobeyond.service.TagService;
import com.yviang.gobeyond.service.TourService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * GoBeyond 10 大核心 Spring AI {@code @Tool} 工具集（8 个基础旅行工具 + 2 个混合推荐只读工具）。
 *
 * <p><b>核心职责与安全边界</b>：</p>
 * <ul>
 *   <li>严格基于真实数据库 Mapper / Service 与 {@link RecommendationService} 返回数据作答，严禁编造线路、景点、价格或用户历史行为；</li>
 *   <li>所有写意向工具（{@link #draftOrder}、{@link #draftInquiry}）仅生成待确认草稿卡，绝不直接落库；</li>
 *   <li>全部结构化输出、执行步骤与站内直达链接统一写入线程隔离的 {@link AiToolContext}，本 Bean 本身无可变状态，完全线程安全；</li>
 *   <li>对数据库中的 JSON 字段（如 {@code meals}、{@code highlights}、{@code includes}、{@code excludes}）执行严格清洗，杜绝原始 JSON 或英文键名泄露至前端。</li>
 * </ul>
 */
@Slf4j
@Component
public class AiTravelTools {

    /** 儿童价折算比例（与 OrderServiceImpl 服务端算价规则保持一致） */
    private static final BigDecimal CHILD_PRICE_RATE = new BigDecimal("0.50");

    /** 咨询类型白名单 */
    private static final Set<String> ALLOWED_INQUIRY_TYPES = Set.of(
            "product", "custom", "service", "complaint", "other"
    );

    /** 推荐理由最大展示字数（与前端卡片单行推荐语规范严格对齐） */
    private static final int MAX_RECOMMEND_REASON_LENGTH = 18;

    /** 单条线路最多透出的匹配标签个数 */
    private static final int MAX_MATCH_TAGS = 2;

    /** 预算分档阈值（与 TourFeatureExtractor 保持一致） */
    private static final BigDecimal BUDGET_LEVEL_LOW_THRESHOLD = new BigDecimal("2600");
    private static final BigDecimal BUDGET_LEVEL_MID_THRESHOLD = new BigDecimal("4500");

    /** 去 AI 味过滤：禁止出现在推荐语中的营销/算法腔表达 */
    private static final Pattern AI_BUZZWORD_PATTERN = Pattern.compile(
            "(?:AI\\s*猜你喜欢|猜你喜欢|大数据洞察|大数据推荐|算法匹配度\\s*\\d+%?|智能算法推荐|智能匹配度\\s*\\d+%?)"
    );

    private static final Pattern DURATION_DAYS_PATTERN = Pattern.compile("(\\d{1,2})\\s*[天日]");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final DestinationService destinationService;
    private final TagService tagService;
    private final TourService tourService;
    private final OrderService orderService;
    private final InquiryService inquiryService;
    private final TourMapper tourMapper;
    private final DestinationMapper destinationMapper;
    private final ItineraryMapper itineraryMapper;
    private final RecommendationService recommendationService;

    /**
     * 主构造函数（Spring 自动装配入口），注入基础旅行领域服务、Mapper 与混合推荐引擎服务。
     */
    @Autowired
    public AiTravelTools(
            DestinationService destinationService,
            TagService tagService,
            TourService tourService,
            OrderService orderService,
            InquiryService inquiryService,
            TourMapper tourMapper,
            DestinationMapper destinationMapper,
            ItineraryMapper itineraryMapper,
            RecommendationService recommendationService
    ) {
        this.destinationService = destinationService;
        this.tagService = tagService;
        this.tourService = tourService;
        this.orderService = orderService;
        this.inquiryService = inquiryService;
        this.tourMapper = tourMapper;
        this.destinationMapper = destinationMapper;
        this.itineraryMapper = itineraryMapper;
        this.recommendationService = recommendationService;
    }

    /**
     * 向后兼容构造函数（供 V2 单测无感知复用，未传入推荐服务时推荐工具自动降级）。
     */
    public AiTravelTools(
            DestinationService destinationService,
            TagService tagService,
            TourService tourService,
            OrderService orderService,
            InquiryService inquiryService,
            TourMapper tourMapper,
            DestinationMapper destinationMapper,
            ItineraryMapper itineraryMapper
    ) {
        this(destinationService, tagService, tourService, orderService, inquiryService,
                tourMapper, destinationMapper, itineraryMapper, null);
    }

    /**
     * 向后兼容构造函数（供 V1 旧单测无感知复用）。
     */
    public AiTravelTools(
            DestinationService destinationService,
            TagService tagService,
            TourService tourService,
            OrderService orderService,
            InquiryService inquiryService,
            TourMapper tourMapper
    ) {
        this(destinationService, tagService, tourService, orderService, inquiryService, tourMapper, null, null, null);
    }

    /**
     * 查询平台全部在售旅游目的地与标签概况。
     *
     * @return 面向大模型与降级引擎的目的地及标签结构化文本摘要
     */
    @Tool(description = "查询 GoBeyond 数据库中全部在售旅游目的地与标签概况，用于回答有哪些地方可去、目的地特色、最佳旅游时间等")
    public String listDestinationsAndTags() {
        AiToolContext.notifyStatus("正在查询在售目的地与标签...");
        List<Destination> destinations = loadActiveDestinations();
        List<Tag> tags = safeList(tagService.getAllTags());

        AiToolContext.addStep("查询在售目的地（" + destinations.size() + "个）与标签概况（" + tags.size() + "个）");
        AiToolContext.setPageLinkIfAbsent("浏览全部精选目的地", "/destinations", Collections.emptyMap());

        StringBuilder sb = new StringBuilder();
        sb.append("当前在售目的地共 ").append(destinations.size()).append(" 个：\n");
        for (Destination d : destinations) {
            sb.append("- ").append(d.getName());
            if (d.getProvince() != null && !d.getProvince().isBlank()) {
                sb.append("（").append(d.getProvince()).append("）");
            }
            sb.append("：起价 ¥").append(d.getPrice() != null ? d.getPrice().stripTrailingZeros().toPlainString() : "待定");
            if (d.getDuration() != null && !d.getDuration().isBlank()) {
                sb.append("，建议").append(d.getDuration());
            }
            if (d.getRating() != null) {
                sb.append("，评分 ").append(d.getRating());
            }
            if (d.getBestTime() != null && !d.getBestTime().isBlank()) {
                sb.append("，最佳季节 ").append(d.getBestTime());
            }
            if (d.getDescription() != null && !d.getDescription().isBlank()) {
                sb.append("；简介：").append(d.getDescription());
            }
            sb.append("\n");
        }

        if (!tags.isEmpty()) {
            String tagNames = tags.stream()
                    .map(Tag::getName)
                    .filter(n -> n != null && !n.isBlank())
                    .distinct()
                    .collect(Collectors.joining("、"));
            sb.append("可用标签：").append(tagNames);
        }
        return sb.toString();
    }

    /**
     * 按关键词、目的地、预算与行程天数检索在售旅游线路，并向 {@link AiToolContext} 写入列表或对比卡片。
     *
     * @param q               可选搜索关键词（景点、玩法或对比词）
     * @param destinationName 可选目的地名称
     * @param maxPrice        可选最高预算（元）
     * @param minDays         可选最少行程天数
     * @param maxDays         可选最多行程天数
     * @return 命中线路摘要文本；无结果时返回放宽条件建议
     */
    @Tool(description = "按关键词、目的地名称、最高预算、最少天数、最多天数检索真实在售旅游线路，并产出线路列表或对比卡片")
    public String searchTours(
            @ToolParam(description = "搜索关键词，如景点、主题或玩法，可选", required = false) String q,
            @ToolParam(description = "目的地名称，如三亚、九寨沟、张家界、桂林、丽江、西藏、川西等，可选", required = false) String destinationName,
            @ToolParam(description = "最高预算价格（人民币元），可选", required = false) BigDecimal maxPrice,
            @ToolParam(description = "最少行程天数，可选", required = false) Integer minDays,
            @ToolParam(description = "最多行程天数，可选", required = false) Integer maxDays
    ) {
        AiToolContext.notifyStatus("正在检索在售线路...");
        List<Tour> tours = queryMatchingTours(q, destinationName, maxPrice, minDays, maxDays);
        boolean isCompareIntent = q != null && (q.contains("对比") || q.contains("比较"));

        AiToolContext.addStep("检索在售旅游线路（命中 " + tours.size() + " 条）");
        recordTourSearchPageLink(q, destinationName, maxPrice, minDays, maxDays);

        if (!tours.isEmpty()) {
            if (isCompareIntent && tours.size() >= 2) {
                addTourCompareCard(tours, "旅游线路多维对比");
            } else {
                addTourListCard(tours, buildSearchCardTitle(destinationName, q, maxPrice));
            }
        }

        if (tours.isEmpty()) {
            return "未检索到完全符合条件的在售线路。建议放宽预算或天数条件，或调用 listDestinationsAndTags 查看当前全部在售目的地。";
        }
        return formatToursSummary(tours);
    }

    /**
     * 按线路 ID 查询在售线路的完整详情、清洗后的费用说明与每日行程安排。
     *
     * @param tourId 旅游线路主键 ID（正整数）
     * @return 面向大模型与用户展示的无原始 JSON 文本详情
     */
    @Tool(description = "根据线路ID查询某条真实在售旅游线路的完整详情、每日行程安排与费用包含/不含说明")
    public String getTourDetail(
            @ToolParam(description = "旅游线路 ID（正整数）") Long tourId
    ) {
        AiToolContext.notifyStatus("正在查询线路详情与每日行程...");
        if (tourId == null || tourId <= 0) {
            AiToolContext.addStep("查询线路详情失败：缺少有效线路 ID");
            return "请提供有效的线路 ID。";
        }
        Tour tour = tourService.getById(tourId);
        if (tour == null) {
            AiToolContext.addStep("查询线路 #" + tourId + "：未找到该线路");
            return "未找到 ID 为 " + tourId + " 的旅游线路。";
        }

        AiToolContext.addStep("查询线路 #" + tourId + "《" + tour.getTitle() + "》详情与每日行程");
        AiToolContext.setPageLink("查看《" + tour.getTitle() + "》详情页", "/tour/" + tourId, Collections.emptyMap());
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("tour-detail", tourId))
                .type("tour_list")
                .title("线路详情：" + tour.getTitle())
                .items(List.of(toTourCardItem(tour)))
                .build());

        StringBuilder sb = new StringBuilder();
        sb.append("线路 #").append(tour.getId()).append("《").append(tour.getTitle()).append("》\n");
        if (tour.getDestinationName() != null) {
            sb.append("目的地：").append(tour.getDestinationName()).append("\n");
        }
        sb.append("售价：¥").append(tour.getPrice()).append("，行程：").append(nullToDash(tour.getDuration()))
                .append("，评分：").append(tour.getRating() != null ? tour.getRating() : "5.0")
                .append("，已订：").append(tour.getBookingCount() != null ? tour.getBookingCount() : 0).append("\n");
        String description = formatPlainOrJsonText(tour.getDescription());
        if (!description.isEmpty()) {
            sb.append("简介：").append(description).append("\n");
        }
        List<String> highlights = parseStringArray(tour.getHighlights());
        if (!highlights.isEmpty()) {
            sb.append("亮点：").append(String.join("、", highlights)).append("\n");
        }
        List<String> includes = parseStringArray(tour.getIncludes());
        if (!includes.isEmpty()) {
            sb.append("费用包含：").append(String.join("、", includes)).append("\n");
        }
        List<String> excludes = parseStringArray(tour.getExcludes());
        if (!excludes.isEmpty()) {
            sb.append("费用不含：").append(String.join("、", excludes)).append("\n");
        }
        List<Itinerary> itineraries = safeList(tour.getItineraries());
        if (!itineraries.isEmpty()) {
            sb.append("每日行程（共").append(itineraries.size()).append("天）：\n");
            for (Itinerary it : itineraries) {
                String dayTitle = nullToDash(formatPlainOrJsonText(it.getTitle()));
                String dayContent = truncate(formatPlainOrJsonText(it.getContent()), 120);
                String mealsText = formatMealsText(it.getMeals());
                String stayText = formatPlainOrJsonText(it.getAccommodation());
                sb.append("  Day ").append(it.getDayNumber()).append(" ").append(dayTitle)
                        .append("：").append(dayContent);
                if (!mealsText.isEmpty()) {
                    sb.append("｜餐饮：").append(mealsText);
                }
                if (!stayText.isEmpty()) {
                    sb.append("｜住宿：").append(stayText);
                }
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    /**
     * 查询当前登录用户的真实订单与咨询记录；匿名访问时下发 {@code auth_required} 登录引导卡片。
     *
     * @return 用户订单与咨询汇总文本，或未登录引导说明
     */
    @Tool(description = "查询当前已登录用户的真实订单与咨询记录；若未登录则返回登录引导卡片")
    public String getMyRecords() {
        AiToolContext.notifyStatus("正在查询我的订单与咨询记录...");
        Long userId = UserContext.getCurrentUserId();
        if (userId == null) {
            AiToolContext.addStep("校验登录态：当前未登录，返回登录引导卡片");
            AiToolContext.addCard(AiCard.builder()
                    .id("auth-required-login")
                    .type("auth_required")
                    .title("请先登录")
                    .message("您当前尚未登录，登录后即可查看您的真实订单与咨询记录。")
                    .redirect("/login")
                    .build());
            return "当前用户未登录，无法查询个人订单与咨询记录。请提示用户前往登录页完成登录。";
        }

        List<Order> orders = safeList(orderService.getOrdersByUserId(userId, null));
        List<InquiryCreateResponse> inquiries = safeList(inquiryService.getMyInquiries(userId));

        AiToolContext.addStep("查询我的订单（" + orders.size() + "条）与咨询记录（" + inquiries.size() + "条）");

        List<Map<String, Object>> orderMaps = orders.stream().map(this::toOrderSummaryMap).toList();
        List<Map<String, Object>> inquiryMaps = inquiries.stream().map(this::toInquirySummaryMap).toList();

        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("my-records", userId))
                .type("my_records")
                .title("我的订单与咨询记录")
                .orders(orderMaps)
                .inquiries(inquiryMaps)
                .build());

        StringBuilder sb = new StringBuilder();
        sb.append("当前用户共有 ").append(orders.size()).append(" 条订单、").append(inquiries.size()).append(" 条咨询记录。\n");
        for (int i = 0; i < Math.min(orders.size(), 5); i++) {
            Order o = orders.get(i);
            sb.append("- 订单 ").append(o.getOrderNo()).append("：《").append(o.getTourTitle())
                    .append("》，出发日期 ").append(o.getDepartureDate())
                    .append("，总价 ¥").append(o.getTotalAmount()).append("，状态 ").append(orderStatusText(o.getStatus())).append("\n");
        }
        for (int i = 0; i < Math.min(inquiries.size(), 5); i++) {
            InquiryCreateResponse inq = inquiries.get(i);
            sb.append("- 咨询 ").append(inq.getInquiryNo()).append("：目的地 ").append(nullToDash(inq.getDestination()))
                    .append("，类型 ").append(inq.getType()).append("，内容：").append(truncate(inq.getContent(), 60)).append("\n");
        }
        return sb.toString();
    }

    /**
     * 校验线路在售状态并按服务端定价规则生成订单确认草稿卡（两步生单第一步，绝不落库）。
     *
     * @param tourId        旅游线路 ID（必填正整数）
     * @param departureDate 出发日期（{@code YYYY-MM-DD}，非法或早于今日时默认回退 7 天后）
     * @param adultCount    成人数（默认 1，上限 50）
     * @param childCount    儿童数（默认 0，上限 50，按成人价 50% 核算）
     * @param contactName   联系人姓名（缺省时自动预填登录用户实名/用户名）
     * @param contactPhone  联系人手机号（缺省时自动预填登录用户手机号）
     * @param remark        订单备注
     * @return 草稿核算说明文本（提醒用户核对并确认）
     */
    @Tool(description = "生成订单确认草稿卡（两步生单，不直接落库）：校验线路在售状态并按服务端规则核算成人/儿童总价")
    public String draftOrder(
            @ToolParam(description = "旅游线路 ID（必填正整数）") Long tourId,
            @ToolParam(description = "出发日期，YYYY-MM-DD 格式，可选（默认7天后）", required = false) String departureDate,
            @ToolParam(description = "成人数量，默认1", required = false) Integer adultCount,
            @ToolParam(description = "儿童数量，默认0", required = false) Integer childCount,
            @ToolParam(description = "联系人姓名，可选", required = false) String contactName,
            @ToolParam(description = "联系人手机号，可选", required = false) String contactPhone,
            @ToolParam(description = "订单备注，可选", required = false) String remark
    ) {
        AiToolContext.notifyStatus("正在核验线路并核算订单草稿...");
        if (tourId == null || tourId <= 0) {
            AiToolContext.addStep("生成下单草稿失败：未指定有效线路 ID");
            return "无法生成下单草稿：请先明确要预订的旅游线路 ID。";
        }

        Tour tour = tourMapper.selectById(tourId);
        if (tour == null) {
            AiToolContext.addStep("校验线路 #" + tourId + "：线路不存在");
            return "未找到 ID 为 " + tourId + " 的旅游线路，无法生成订单草稿。";
        }
        if (!Integer.valueOf(1).equals(tour.getStatus()) || tour.getPrice() == null || tour.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
            AiToolContext.addStep("校验线路 #" + tourId + "：线路当前不可预订");
            return "线路《" + tour.getTitle() + "》当前暂不可预订。";
        }

        LocalDate resolvedDate = resolveDepartureDate(departureDate);
        int adults = (adultCount == null || adultCount < 1) ? 1 : Math.min(adultCount, 50);
        int children = (childCount == null || childCount < 0) ? 0 : Math.min(childCount, 50);

        BigDecimal adultPrice = tour.getPrice().setScale(2, RoundingMode.HALF_UP);
        BigDecimal childPrice = adultPrice.multiply(CHILD_PRICE_RATE).setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalAmount = adultPrice.multiply(BigDecimal.valueOf(adults))
                .add(childPrice.multiply(BigDecimal.valueOf(children)))
                .setScale(2, RoundingMode.HALF_UP);

        User currentUser = UserContext.get();
        String resolvedName = firstNonBlank(contactName,
                currentUser != null ? firstNonBlank(currentUser.getRealName(), currentUser.getUsername()) : "");
        String resolvedPhone = firstNonBlank(contactPhone,
                currentUser != null ? currentUser.getPhone() : "");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("tourId", tour.getId());
        payload.put("tourTitle", tour.getTitle());
        payload.put("tourImage", tour.getImage());
        payload.put("destinationName", tour.getDestinationName());
        payload.put("duration", tour.getDuration());
        payload.put("departureDate", resolvedDate.toString());
        payload.put("adultCount", adults);
        payload.put("childCount", children);
        payload.put("adultPrice", adultPrice);
        payload.put("childPrice", childPrice);
        payload.put("totalAmount", totalAmount);
        payload.put("contactName", resolvedName);
        payload.put("contactPhone", resolvedPhone);
        payload.put("remark", remark != null ? remark.trim() : "");
        payload.put("requiresAuth", currentUser == null);

        AiToolContext.addStep("校验线路《" + tour.getTitle() + "》并核算订单草稿总价 ¥" + totalAmount + "（未落库）");
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("order-draft", tour.getId(), resolvedDate, adults, children))
                .type("order_draft")
                .title("订单确认草稿（待确认）")
                .payload(payload)
                .build());

        return "已生成《" + tour.getTitle() + "》订单确认草稿（尚未落库）：出发日期 " + resolvedDate
                + "，成人 " + adults + " 人（¥" + adultPrice + "/人），儿童 " + children + " 人（¥" + childPrice + "/人），"
                + "服务端核算总价 ¥" + totalAmount + "。请提醒用户在草稿卡片中核对联系人信息后点击确认下单。";
    }

    /**
     * 生成定制或产品咨询确认草稿卡（两步提交第一步，绝不落库）。
     *
     * @param tourId          关联线路 ID（可选；存在时自动写入 {@code source=tour_detail} 追踪字段）
     * @param destinationName 意向目的地名称（可选）
     * @param inquiryType     咨询类型白名单值（缺省时按是否关联线路自动推断 {@code product/custom}）
     * @param contactName     联系人姓名（可选）
     * @param contactPhone    联系电话（可选）
     * @param travelDate      计划出行日期 {@code YYYY-MM-DD}（可选）
     * @param travelersCount  出行人数（默认 2，上限 99）
     * @param budget          预算描述（可选）
     * @param content         咨询需求正文（可选）
     * @return 草稿整理说明文本
     */
    @Tool(description = "生成定制/产品咨询确认草稿卡（两步提交，不直接落库），供用户核对后一键提交给旅行顾问")
    public String draftInquiry(
            @ToolParam(description = "关联旅游线路 ID，可选", required = false) Long tourId,
            @ToolParam(description = "意向目的地名称，可选", required = false) String destinationName,
            @ToolParam(description = "咨询类型：product/custom/service/complaint/other，默认 custom", required = false) String inquiryType,
            @ToolParam(description = "联系人姓名，可选", required = false) String contactName,
            @ToolParam(description = "联系电话，可选", required = false) String contactPhone,
            @ToolParam(description = "计划出行日期 YYYY-MM-DD，可选", required = false) String travelDate,
            @ToolParam(description = "出行人数，默认2", required = false) Integer travelersCount,
            @ToolParam(description = "预算范围，如 5000元/人，可选", required = false) String budget,
            @ToolParam(description = "咨询需求详情，可选", required = false) String content
    ) {
        AiToolContext.notifyStatus("正在整理定制咨询草稿...");
        Tour tour = (tourId != null && tourId > 0) ? tourMapper.selectById(tourId) : null;

        String resolvedType = normalizeInquiryType(inquiryType, tour != null);
        String resolvedDestination = firstNonBlank(
                destinationName,
                tour != null ? firstNonBlank(tour.getDestinationName(), tour.getTitle()) : ""
        );

        User currentUser = UserContext.get();
        String resolvedName = firstNonBlank(contactName,
                currentUser != null ? firstNonBlank(currentUser.getRealName(), currentUser.getUsername()) : "");
        String resolvedPhone = firstNonBlank(contactPhone,
                currentUser != null ? currentUser.getPhone() : "");
        String resolvedEmail = currentUser != null ? firstNonBlank(currentUser.getEmail()) : "";

        int peopleCount = (travelersCount == null || travelersCount < 1) ? 2 : Math.min(travelersCount, 99);
        String resolvedDate = normalizeOptionalDate(travelDate);
        String resolvedContent = firstNonBlank(content,
                buildDefaultInquiryContent(resolvedDestination, tour, peopleCount, budget));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", resolvedName);
        payload.put("phone", resolvedPhone);
        payload.put("email", resolvedEmail);
        payload.put("type", resolvedType);
        payload.put("destination", resolvedDestination);
        payload.put("travelDate", resolvedDate);
        payload.put("peopleCount", peopleCount);
        payload.put("budget", budget != null ? budget.trim() : "");
        payload.put("content", resolvedContent);
        if (tour != null) {
            payload.put("tourId", tour.getId());
            payload.put("tourTitle", tour.getTitle());
            payload.put("source", "tour_detail");
            payload.put("sourceId", tour.getId());
        }
        payload.put("requiresAuth", currentUser == null);

        AiToolContext.addStep("整理定制咨询草稿（未落库，待用户核对提交）");
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("inquiry-draft", resolvedType, tour != null ? tour.getId() : resolvedDestination, peopleCount))
                .type("inquiry_draft")
                .title("咨询确认草稿（待确认）")
                .payload(payload)
                .build());

        return "已为您整理好旅行咨询草稿（尚未落库）：类型 " + resolvedType
                + (resolvedDestination.isEmpty() ? "" : "，意向目的地 " + resolvedDestination)
                + "，人数 " + peopleCount + " 人。请提醒用户在卡片中完善联系人姓名与手机号后点击确认提交。";
    }

    /**
     * 结合真实目的地、在售线路与每日行程数据，生成结构化定制行程单与 5 项预算拆分卡片（{@code type=custom_itinerary}）。
     *
     * @param destinationName 目的地名称（可选，缺失时回退首个在售目的地）
     * @param days            行程天数（1~14 天，缺省时参考匹配线路或目的地建议时长）
     * @param budget          总预算金额（人民币元，缺省时按匹配线路单价与人数推算）
     * @param travelers       出行人数（默认 2 人，上限 50）
     * @param preference      旅行偏好（如亲子、摄影、徒步、休闲等，可选）
     * @return 定制行程摘要说明（正文无需重复全部逐日明细）
     */
    @Tool(description = "根据目的地、天数、总预算、出行人数与旅行偏好，结合数据库真实目的地、在售线路与每日行程数据，生成结构化定制行程单与预算拆分卡片（type=custom_itinerary）")
    public String generateCustomItinerary(
            @ToolParam(description = "目的地名称，如川西、三亚、九寨沟、张家界、桂林、丽江、西藏、江南等", required = false) String destinationName,
            @ToolParam(description = "行程天数（1~14天），可选，默认4~5天", required = false) Integer days,
            @ToolParam(description = "总预算（人民币元），可选", required = false) BigDecimal budget,
            @ToolParam(description = "出行人数，可选，默认2人", required = false) Integer travelers,
            @ToolParam(description = "旅行偏好，如亲子、摄影、徒步、休闲、美食、蜜月等，可选", required = false) String preference
    ) {
        AiToolContext.notifyStatus("正在生成定制行程单...");

        Destination matchedDest = findDestinationByName(destinationName);
        String resolvedDestName = trimToNull(destinationName);
        if (matchedDest != null && matchedDest.getName() != null && !matchedDest.getName().isBlank()) {
            resolvedDestName = matchedDest.getName();
        }
        if (resolvedDestName == null) {
            List<Destination> allDests = loadActiveDestinations();
            if (!allDests.isEmpty()) {
                matchedDest = allDests.get(0);
                resolvedDestName = matchedDest.getName();
            } else {
                resolvedDestName = "三亚";
            }
        }

        int resolvedTravelers = (travelers == null || travelers < 1) ? 2 : Math.min(travelers, 50);
        String resolvedPref = trimToNull(preference);

        // 查询关联在售线路与真实每日行程
        Tour matchedTour = findBestMatchingTour(matchedDest, resolvedDestName, days);
        List<Itinerary> realItineraries = loadTourItineraries(matchedTour);

        int resolvedDays = resolveItineraryDays(days, matchedTour, matchedDest);
        int totalBudget = resolveItineraryBudget(budget, matchedTour, matchedDest, resolvedDays, resolvedTravelers);

        List<Map<String, Object>> budgetBreakdown = buildBudgetBreakdown(
                totalBudget, resolvedDestName, resolvedDays, resolvedTravelers, matchedTour
        );
        List<Map<String, Object>> dailyPlan = buildDailyPlan(
                resolvedDestName, resolvedDays, resolvedPref, matchedDest, matchedTour, realItineraries
        );

        String title = resolvedDestName + resolvedDays + "日定制行程方案"
                + (resolvedPref != null ? "（" + resolvedPref + "）" : "");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("destinationName", resolvedDestName);
        payload.put("days", resolvedDays);
        payload.put("travelers", resolvedTravelers);
        payload.put("totalBudget", totalBudget);
        payload.put("budgetBreakdown", budgetBreakdown);
        payload.put("dailyPlan", dailyPlan);

        AiToolContext.addStep("结合真实数据库生成" + resolvedDestName + resolvedDays + "日定制行程单与预算拆分");
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("itinerary", resolvedDestName, resolvedDays, resolvedTravelers, totalBudget, resolvedPref))
                .type("custom_itinerary")
                .title(title)
                .payload(payload)
                .build());

        if (matchedDest != null && matchedDest.getId() != null) {
            AiToolContext.setPageLinkIfAbsent(
                    "前往" + resolvedDestName + "详情页",
                    "/destination/" + matchedDest.getId(),
                    Collections.emptyMap()
            );
        }

        StringBuilder sb = new StringBuilder();
        sb.append("已生成《").append(title).append("》结构化行程卡片（").append(resolvedTravelers)
                .append("人，总预算 ¥").append(totalBudget).append("，共 ").append(resolvedDays).append(" 天）。");
        if (matchedTour != null) {
            sb.append("参考了在售线路《").append(matchedTour.getTitle()).append("》（¥")
                    .append(matchedTour.getPrice()).append("/人）及真实行程节点。");
        }
        sb.append("详细每日安排与预算拆分已在下方卡片中完整呈现，正文只需做精炼亮点总结即可。");
        return sb.toString();
    }

    /**
     * 按目的地地理气候画像（高原/海岛/西北/山岳/水乡/通用）、行程天数与出行季节，生成可勾选行前装备清单卡片。
     *
     * <p>卡片会分配基于「目的地 + 天数 + 季节」的确定性稳定 {@code id}，保证前端 {@code localStorage}
     * 跨刷新持久化勾选进度时键名稳定可恢复。</p>
     *
     * @param destinationName 目的地名称（可选）
     * @param days            行程天数（1~30 天，默认 5 天）
     * @param season          出行季节（缺省时按当前自然月推算）
     * @return 装备清单生成摘要
     */
    @Tool(description = "根据目的地气候地理特点、行程天数与出行季节，生成可勾选的行前装备与打包清单卡片（type=packing_checklist）")
    public String generatePackingChecklist(
            @ToolParam(description = "目的地名称，如川西、西藏、三亚、江南、新疆喀纳斯、张家界、九寨沟等", required = false) String destinationName,
            @ToolParam(description = "行程天数（1~30天），可选，默认5天", required = false) Integer days,
            @ToolParam(description = "出行季节，如春季、夏季、秋季、冬季，可选", required = false) String season
    ) {
        AiToolContext.notifyStatus("正在生成行前装备清单...");

        Destination matchedDest = findDestinationByName(destinationName);
        String resolvedDestName = trimToNull(destinationName);
        if (resolvedDestName == null) {
            resolvedDestName = (matchedDest != null && matchedDest.getName() != null) ? matchedDest.getName() : "精选目的地";
        }
        int resolvedDays = (days == null || days < 1) ? 5 : Math.min(days, 30);
        String resolvedSeason = resolveSeason(season, matchedDest);
        String climateProfile = detectClimateProfile(resolvedDestName);

        List<Map<String, Object>> groups = buildPackingGroups(climateProfile, resolvedDays, resolvedSeason);
        String title = resolvedDestName + resolvedDays + "日行前装备清单（" + resolvedSeason + "）";

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("destinationName", resolvedDestName);
        payload.put("days", resolvedDays);
        payload.put("season", resolvedSeason);
        payload.put("groups", groups);

        AiToolContext.addStep("结合" + resolvedDestName + "气候与" + resolvedSeason + "特征生成行前装备清单");
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("packing", resolvedDestName, resolvedDays, resolvedSeason))
                .type("packing_checklist")
                .title(title)
                .payload(payload)
                .build());

        if (matchedDest != null && matchedDest.getId() != null) {
            AiToolContext.setPageLinkIfAbsent(
                    "前往" + matchedDest.getName() + "详情页",
                    "/destination/" + matchedDest.getId(),
                    Collections.emptyMap()
            );
        }

        int totalItems = groups.stream()
                .mapToInt(g -> ((List<?>) g.get("items")).size())
                .sum();
        return "已生成《" + title + "》交互式装备清单卡片（共 " + groups.size() + " 个分类、" + totalItems
                + " 项装备，针对" + climateProfileLabel(climateProfile) + "专项优化）。详细清单已在下方卡片中呈现，正文只需提示核心注意事项即可。";
    }

    /**
     * 接入混合推荐引擎的个性化线路推荐只读工具（支持登录用户画像、匿名访客会话画像及当季冷启动兜底）。
     *
     * <p>自动从 {@link UserContext} 读取当前登录用户 ID、从 {@link AiToolContext} 读取请求头透传的
     * {@code visitorId}，调用 {@link RecommendationService#recommendForUser} 获取带可解释理由与匹配标签的推荐结果，
     * 产出带 {@code recommendReason}（严格不超过 18 字、去 AI 味）与 {@code matchTags}（最多 2 个）的 {@code tour_list} 卡片，
     * 并设置站内匹配度排序页链接（{@code /tours?sort=match}）。</p>
     *
     * @param destinationName 可选目的地名称过滤
     * @param maxPrice        可选最高预算过滤（元），同步映射为推荐预算档位提示
     * @param minDays         可选最少行程天数过滤
     * @param maxDays         可选最多行程天数过滤
     * @param theme           可选主题/风格标签（如亲子、纯玩团、徒步、海岛、雪山，支持顿号/逗号分隔）
     * @param limit           返回条数上限（范围 1~8，默认 4）
     * @return 面向大模型与降级引擎的真实推荐摘要（明确标明个性化/冷启动状态与逐条真实 reasonText）
     */
    @Tool(description = "结合当前用户或访客的真实旅行偏好、浏览收藏记录与当季时令，从混合推荐引擎挑选个性化在售旅游线路，适用于“帮我推荐/适合我的/去哪玩好”等开放式推荐诉求")
    public String recommendPersonalizedTours(
            @ToolParam(description = "意向目的地名称，如三亚、九寨沟、川西、丽江、西藏等，可选", required = false) String destinationName,
            @ToolParam(description = "最高预算价格（人民币元），可选", required = false) BigDecimal maxPrice,
            @ToolParam(description = "最少行程天数，可选", required = false) Integer minDays,
            @ToolParam(description = "最多行程天数，可选", required = false) Integer maxDays,
            @ToolParam(description = "旅行主题、风格或标签，如亲子、纯玩团、徒步、摄影、海岛、雪山等，可选", required = false) String theme,
            @ToolParam(description = "返回推荐条数（1~8，默认4），可选", required = false) Integer limit
    ) {
        AiToolContext.notifyStatus("正在结合您的偏好与浏览记录挑选线路...");

        int safeLimit = (limit == null || limit < 1) ? 4 : Math.min(limit, 8);
        String dest = trimToNull(destinationName);
        String themeVal = trimToNull(theme);
        Long userId = UserContext.getCurrentUserId();
        String visitorId = AiToolContext.getVisitorId();
        boolean hasHardFilters = dest != null || maxPrice != null || minDays != null || maxDays != null;

        List<String> themeTokens = parseThemeTokens(themeVal);
        RecommendQuery query = new RecommendQuery();
        query.setScene("ai");
        // 携带显式硬过滤条件时放大候选池至 20 条，避免过滤后条数不足
        query.setLimit(hasHardFilters ? 20 : safeLimit);
        if (!themeTokens.isEmpty()) {
            query.setTags(themeTokens);
            query.setTravelStyles(themeTokens);
        }
        if (maxPrice != null && maxPrice.compareTo(BigDecimal.ZERO) > 0) {
            query.setBudgetLevel(mapBudgetLevel(maxPrice));
        }
        if (minDays != null || maxDays != null) {
            query.setDaysRange(mapDaysRange(minDays, maxDays));
        }

        PersonalizedRecommendationResponse recResp = null;
        List<RecommendedTourVO> selectedItems = new ArrayList<>();
        if (recommendationService != null) {
            recResp = recommendationService.recommendForUser(userId, visitorId, query);
            List<RecommendedTourVO> rawItems = (recResp != null && recResp.getItems() != null)
                    ? recResp.getItems()
                    : Collections.emptyList();
            for (RecommendedTourVO vo : rawItems) {
                if (vo == null || vo.getTour() == null) {
                    continue;
                }
                if (matchesHardFilters(vo.getTour(), dest, maxPrice, minDays, maxDays)) {
                    selectedItems.add(vo);
                    if (selectedItems.size() >= safeLimit) {
                        break;
                    }
                }
            }
            // 若混合推荐池经目的地/预算/天数硬过滤后为空，补查符合硬条件的在售线路并按用户画像二次打分排序
            if (selectedItems.isEmpty() && hasHardFilters) {
                List<Tour> candidates = queryMatchingTours(themeVal, dest, maxPrice, minDays, maxDays);
                if (!candidates.isEmpty()) {
                    List<RecommendedTourVO> ranked = recommendationService.rankCandidateTours(candidates, userId, visitorId, query);
                    if (ranked != null && !ranked.isEmpty()) {
                        selectedItems.addAll(ranked.stream().limit(safeLimit).toList());
                    } else {
                        for (Tour t : candidates.stream().limit(safeLimit).toList()) {
                            selectedItems.add(wrapFallbackRecommendation(t, dest != null ? ("符合" + dest + "条件") : "符合筛选条件", themeTokens));
                        }
                    }
                }
            }
        } else {
            // 未注入 RecommendationService（如历史单元测试）时的平滑降级路径
            List<Tour> fallbackTours = hasHardFilters || themeVal != null
                    ? queryMatchingTours(themeVal, dest, maxPrice, minDays, maxDays)
                    : safeList(tourService.getHotTours(safeLimit));
            if (fallbackTours.isEmpty() && !hasHardFilters) {
                fallbackTours = safeList(tourService.getAllActive());
            }
            for (Tour t : fallbackTours.stream().limit(safeLimit).toList()) {
                selectedItems.add(wrapFallbackRecommendation(t, "当季热推", themeTokens));
            }
        }

        boolean isPersonalized = recResp != null && recResp.isPersonalized();
        String strategy = recResp != null && recResp.getStrategy() != null ? recResp.getStrategy() : "cold_start";
        UserProfileSummaryVO profileSummary = recResp != null ? recResp.getProfileSummary() : null;
        boolean hasExplicitPrefs = profileSummary != null && profileSummary.isHasExplicitPreferences();

        AiToolContext.setRecommendationMeta(new AiToolContext.RecommendationMeta(
                "personalized",
                strategy,
                isPersonalized,
                userId != null,
                hasExplicitPrefs,
                dest,
                null,
                maxPrice
        ));
        recordRecommendationPageLink(dest, maxPrice, minDays, maxDays, themeVal);

        if (selectedItems.isEmpty()) {
            AiToolContext.addStep("调用混合推荐引擎挑选线路（当前严格条件下未命中）");
            return "在您指定的目的地、预算或天数条件下暂未找到完全匹配的在售线路。建议适当放宽预算或天数范围后再重新挑选。";
        }

        String cardTitle = buildPersonalizedCardTitle(dest, themeVal, isPersonalized);
        addRecommendedTourListCard(selectedItems, cardTitle);
        AiToolContext.addStep("结合" + (isPersonalized ? "偏好与浏览记录" : "当季时令与筛选条件")
                + "推荐在售线路（命中 " + selectedItems.size() + " 条）");

        return formatPersonalizedRecommendationSummary(
                selectedItems, isPersonalized, strategy, profileSummary, dest, maxPrice, minDays, maxDays, themeVal, userId != null
        );
    }

    /**
     * 探索与指定线路或目的地风格相近的替代/平替线路只读工具。
     *
     * <p>支持直接按 {@code tourId} 查询相似线路，或在未指定 {@code tourId} 时先按 {@code destinationName} /
     * 关键词定位基准在售线路，再调用 {@link RecommendationService#recommendSimilarTours} 获取相似结果并产出
     * 附带 {@code recommendReason} 与 {@code matchTags} 的 {@code tour_list} 卡片。</p>
     *
     * @param tourId          可选基准旅游线路 ID（正整数）
     * @param destinationName 可选基准目的地名称或线路关键词（未传 {@code tourId} 时用于定位基准线路）
     * @param limit           返回相似线路条数上限（范围 1~6，默认 3）
     * @return 面向大模型与降级引擎的相似线路摘要文本（附真实相似依据）
     */
    @Tool(description = "根据指定线路 ID 或目的地/关键词，查找风格、主题或体验相近的相似替代线路（平替），适用于“类似/差不多/同类型/替代/平替”诉求")
    public String exploreSimilarTours(
            @ToolParam(description = "基准旅游线路 ID（正整数），可选", required = false) Long tourId,
            @ToolParam(description = "基准目的地名称或线路关键词（未传 tourId 时用于定位基准线路），可选", required = false) String destinationName,
            @ToolParam(description = "返回相似线路条数（1~6，默认3），可选", required = false) Integer limit
    ) {
        AiToolContext.notifyStatus("正在检索风格与玩法相近的替代线路...");

        int safeLimit = (limit == null || limit < 1) ? 3 : Math.min(limit, 6);
        Long userId = UserContext.getCurrentUserId();
        String visitorId = AiToolContext.getVisitorId();
        String destOrKeyword = trimToNull(destinationName);

        Tour baseTour = resolveBaseTourForSimilarity(tourId, destOrKeyword);
        if (baseTour == null || baseTour.getId() == null) {
            AiToolContext.addStep("检索相似线路：未定位到有效基准线路");
            return "暂未找到对应的基准线路，请告诉我您参考的具体线路名称、编号或目的地，我再为您寻找风格相近的替代线路。";
        }

        List<RecommendedTourVO> similarItems = new ArrayList<>();
        if (recommendationService != null) {
            List<RecommendedTourVO> raw = recommendationService.recommendSimilarTours(
                    baseTour.getId(), userId, visitorId, safeLimit
            );
            if (raw != null) {
                for (RecommendedTourVO vo : raw) {
                    if (vo != null && vo.getTour() != null && !Objects.equals(vo.getTour().getId(), baseTour.getId())) {
                        similarItems.add(vo);
                        if (similarItems.size() >= safeLimit) {
                            break;
                        }
                    }
                }
            }
        } else {
            // 未注入推荐服务时的平滑降级：排除基准线路后从在售线路补齐
            List<Tour> pool = safeList(tourService.getAllActive());
            if (pool.isEmpty()) {
                pool = safeList(tourService.getHotTours(safeLimit + 1));
            }
            for (Tour t : pool) {
                if (t != null && t.getId() != null && !Objects.equals(t.getId(), baseTour.getId())) {
                    similarItems.add(wrapFallbackRecommendation(t, "玩法相近替代", Collections.emptyList()));
                    if (similarItems.size() >= safeLimit) {
                        break;
                    }
                }
            }
        }

        boolean hasExplicitPrefs = false;
        if (recommendationService != null && userId != null) {
            try {
                UserProfileSummaryVO summary = recommendationService.getUserProfileSummary(userId, visitorId);
                hasExplicitPrefs = summary != null && summary.isHasExplicitPreferences();
            } catch (Exception ignored) {
                // 仅用于辅助追问，读取失败不影响主流程
            }
        }

        AiToolContext.setRecommendationMeta(new AiToolContext.RecommendationMeta(
                "similar",
                "similar_tour",
                false,
                userId != null,
                hasExplicitPrefs,
                baseTour.getDestinationName(),
                baseTour.getTitle(),
                null
        ));
        recordRecommendationPageLink(null, null, null, null, null);

        if (similarItems.isEmpty()) {
            AiToolContext.addStep("检索与《" + baseTour.getTitle() + "》相似的线路（暂无其他替代线路）");
            return "当前在售线路中暂未找到与《" + baseTour.getTitle() + "》足够接近的替代方案，建议换一个目的地或放宽天数预算看看。";
        }

        String cardTitle = "与《" + baseTour.getTitle() + "》相似的线路";
        addRecommendedTourListCard(similarItems, cardTitle);
        AiToolContext.addStep("检索与《" + baseTour.getTitle() + "》相似的线路（命中 " + similarItems.size() + " 条）");

        return formatSimilarRecommendationSummary(baseTour, similarItems);
    }

    // ==================== 内部复用辅助方法（供本地降级引擎与推荐工具复用） ====================

    /**
     * 生成确定性的稳定卡片标识（{@code prefix-<12位SHA-256十六进制>}），用于前端状态持久化与卡片去重。
     *
     * <p>相同业务语义输入（如 {@code packing_checklist} 的「目的地 + 天数 + 季节」）始终产出一致 ID，
     * 保证前端 {@code localStorage} 勾选进度跨刷新稳定恢复。</p>
     *
     * @param prefix 卡片类型前缀（仅限 ASCII 字母数字与连字符）
     * @param parts  决定卡片语义稳定性的业务关键字段
     * @return 仅含安全 ASCII 字符的稳定卡片 ID
     */
    public static String buildStableCardId(String prefix, Object... parts) {
        String safePrefix = (prefix == null || prefix.isBlank()) ? "card" : prefix.trim().toLowerCase();
        StringBuilder canonical = new StringBuilder(safePrefix);
        if (parts != null) {
            for (Object part : parts) {
                canonical.append('|');
                if (part != null) {
                    canonical.append(String.valueOf(part).trim());
                }
            }
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(12);
            for (int i = 0; i < 6; i++) {
                hex.append(String.format("%02x", digest[i] & 0xff));
            }
            return safePrefix + "-" + hex;
        } catch (NoSuchAlgorithmException ex) {
            // JDK 标准实现恒支持 SHA-256，此处仅作防御兜底
            return safePrefix + "-" + Integer.toHexString(canonical.toString().hashCode());
        }
    }

    /**
     * 记录条件检索对应的站内线路列表页直达链接（{@code /tours} + 结构化筛选 query 参数）。
     *
     * @param q               搜索关键词
     * @param destinationName 目的地名称
     * @param maxPrice        最高预算
     * @param minDays         最少天数
     * @param maxDays         最多天数
     */
    public void recordTourSearchPageLink(String q, String destinationName, BigDecimal maxPrice, Integer minDays, Integer maxDays) {
        Map<String, Object> query = new LinkedHashMap<>();
        String trimmedDest = trimToNull(destinationName);
        if (trimmedDest != null) {
            Long destId = findDestinationIdByName(trimmedDest);
            if (destId != null) {
                query.put("destinationId", destId);
            } else {
                query.put("q", trimmedDest);
            }
        }
        String trimmedQ = trimToNull(q);
        if (trimmedQ != null && !query.containsKey("q")) {
            String cleaned = trimmedQ.replace("对比", "").replace("比较", "").trim();
            if (!cleaned.isEmpty()) {
                query.put("q", cleaned);
            }
        }
        if (maxPrice != null) {
            query.put("maxPrice", maxPrice.stripTrailingZeros().toPlainString());
        }
        if (minDays != null) {
            query.put("minDays", minDays);
        }
        if (maxDays != null) {
            query.put("maxDays", maxDays);
        }
        AiToolContext.setPageLink("去精选线路页查看全部筛选结果", "/tours", query);
    }

    /**
     * 记录推荐场景对应的站内直达链接（固定携带 {@code sort=match}，并附带本次有效筛选参数）。
     *
     * @param destinationName 目的地名称
     * @param maxPrice        最高预算
     * @param minDays         最少天数
     * @param maxDays         最多天数
     * @param theme           主题或标签关键词
     */
    public void recordRecommendationPageLink(String destinationName, BigDecimal maxPrice, Integer minDays, Integer maxDays, String theme) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("sort", "match");
        String trimmedDest = trimToNull(destinationName);
        if (trimmedDest != null) {
            Long destId = findDestinationIdByName(trimmedDest);
            if (destId != null) {
                query.put("destinationId", destId);
            } else {
                query.put("q", trimmedDest);
            }
        }
        String trimmedTheme = trimToNull(theme);
        if (trimmedTheme != null && !query.containsKey("q")) {
            query.put("q", trimmedTheme);
        }
        if (maxPrice != null) {
            query.put("maxPrice", maxPrice.stripTrailingZeros().toPlainString());
        }
        if (minDays != null) {
            query.put("minDays", minDays);
        }
        if (maxDays != null) {
            query.put("maxDays", maxDays);
        }
        AiToolContext.setPageLink("去精选线路页按匹配度查看更多", "/tours", query);
    }

    /**
     * 按多维条件查询真实在售旅游线路（关键词未命中时自动降级尝试按标签名称二次检索）。
     *
     * @param q               搜索关键词
     * @param destinationName 目的地名称
     * @param maxPrice        最高预算
     * @param minDays         最少天数
     * @param maxDays         最多天数
     * @return 命中的在售线路列表（永不为 {@code null}）
     */
    public List<Tour> queryMatchingTours(String q, String destinationName, BigDecimal maxPrice, Integer minDays, Integer maxDays) {
        TourQueryRequest req = new TourQueryRequest();
        req.setPage(1);
        req.setSize(10);
        req.setMaxPrice(maxPrice);
        req.setMinDays(minDays);
        req.setMaxDays(maxDays);

        String trimmedDest = trimToNull(destinationName);
        String trimmedQ = trimToNull(q);

        if (trimmedDest != null) {
            Long matchedDestId = findDestinationIdByName(trimmedDest);
            if (matchedDestId != null) {
                req.setDestinationId(matchedDestId);
            } else {
                req.setKeyword(trimmedDest);
            }
        }
        if (trimmedQ != null && req.getKeyword() == null) {
            String cleaned = trimmedQ.replace("对比", "").replace("比较", "").trim();
            if (!cleaned.isEmpty()) {
                req.setKeyword(cleaned);
            }
        }

        PageResult<Tour> page = tourService.queryTours(req);
        List<Tour> tours = (page != null && page.getList() != null) ? new ArrayList<>(page.getList()) : new ArrayList<>();

        // 如果按关键词未命中，尝试按标签名匹配
        if (tours.isEmpty() && trimmedQ != null) {
            Long tagId = findTourTagIdByKeyword(trimmedQ);
            if (tagId != null) {
                TourQueryRequest tagReq = new TourQueryRequest();
                tagReq.setPage(1);
                tagReq.setSize(10);
                tagReq.setTagId(tagId);
                tagReq.setMaxPrice(maxPrice);
                tagReq.setMinDays(minDays);
                tagReq.setMaxDays(maxDays);
                PageResult<Tour> tagPage = tourService.queryTours(tagReq);
                if (tagPage != null && tagPage.getList() != null) {
                    tours = new ArrayList<>(tagPage.getList());
                }
            }
        }
        return tours;
    }

    /**
     * 将普通在售线路列表封装为带稳定 ID 的 {@code tour_list} 卡片并写入当前上下文（最多展示 6 条）。
     *
     * @param tours 在售线路列表
     * @param title 卡片标题
     */
    public void addTourListCard(List<Tour> tours, String title) {
        if (tours == null || tours.isEmpty()) {
            return;
        }
        List<Tour> limited = tours.stream().limit(6).toList();
        List<Map<String, Object>> items = limited.stream()
                .map(this::toTourCardItem)
                .toList();
        String tourIdsKey = limited.stream()
                .map(t -> String.valueOf(t.getId()))
                .collect(Collectors.joining(","));
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("tour-list", title, tourIdsKey))
                .type("tour_list")
                .title(title)
                .items(items)
                .build());
    }

    /**
     * 将混合推荐引擎返回的 {@link RecommendedTourVO} 列表封装为 {@code tour_list} 卡片，
     * 每条线路附带去 AI 味、长度不超过 18 字的 {@code recommendReason} 与最多 2 个 {@code matchTags}。
     *
     * @param recommendations 推荐结果视图列表
     * @param title           卡片标题
     */
    public void addRecommendedTourListCard(List<RecommendedTourVO> recommendations, String title) {
        if (recommendations == null || recommendations.isEmpty()) {
            return;
        }
        List<RecommendedTourVO> limited = recommendations.stream()
                .filter(vo -> vo != null && vo.getTour() != null)
                .limit(6)
                .toList();
        if (limited.isEmpty()) {
            return;
        }
        List<Map<String, Object>> items = limited.stream()
                .map(this::toRecommendedTourCardItem)
                .toList();
        String tourIdsKey = limited.stream()
                .map(vo -> String.valueOf(vo.getTour().getId()))
                .collect(Collectors.joining(","));
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("tour-list-rec", title, tourIdsKey))
                .type("tour_list")
                .title(title)
                .items(items)
                .build());
    }

    /**
     * 将多条在售线路封装为带稳定 ID 的 {@code tour_compare} 横向对比卡片（最多对比 4 条）。
     *
     * @param tours 待对比的在售线路列表
     * @param title 卡片标题
     */
    public void addTourCompareCard(List<Tour> tours, String title) {
        if (tours == null || tours.isEmpty()) {
            return;
        }
        List<Tour> limited = tours.stream().limit(4).toList();
        List<Map<String, Object>> items = limited.stream()
                .map(this::toTourCardItem)
                .toList();
        String tourIdsKey = limited.stream()
                .map(t -> String.valueOf(t.getId()))
                .collect(Collectors.joining(","));
        AiToolContext.addCard(AiCard.builder()
                .id(buildStableCardId("tour-compare", title, tourIdsKey))
                .type("tour_compare")
                .title(title)
                .items(items)
                .build());
    }

    /**
     * 将单条 {@link Tour} 实体映射为前端 {@code tour_list / tour_compare} 约定的条目字段映射。
     *
     * @param tour 在售线路实体
     * @return 与前端卡片契约对齐的有序字段映射
     */
    public Map<String, Object> toTourCardItem(Tour tour) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", tour.getId());
        item.put("title", tour.getTitle());
        item.put("subtitle", tour.getSubtitle());
        item.put("destinationId", tour.getDestinationId());
        item.put("destinationName", tour.getDestinationName());
        item.put("price", tour.getPrice());
        item.put("originalPrice", tour.getOriginalPrice());
        item.put("duration", tour.getDuration());
        item.put("durationDays", tour.getDurationDays());
        item.put("rating", tour.getRating());
        item.put("sales", tour.getBookingCount() != null ? tour.getBookingCount() : 0);
        item.put("coverImage", tour.getImage());
        item.put("highlights", parseStringArray(tour.getHighlights()));
        List<String> tagNames = safeList(tour.getTags()).stream()
                .map(Tag::getName)
                .filter(n -> n != null && !n.isBlank())
                .toList();
        item.put("tags", tagNames);
        return item;
    }

    /**
     * 将推荐引擎输出的 {@link RecommendedTourVO} 转换为带可解释推荐理由与匹配标签的前端线路卡片项。
     *
     * @param vo 推荐结果视图对象
     * @return 包含 {@code recommendReason}（<=18 字）与 {@code matchTags}（<=2 个）的有序映射
     */
    public Map<String, Object> toRecommendedTourCardItem(RecommendedTourVO vo) {
        Map<String, Object> item = toTourCardItem(vo.getTour());
        List<String> matchTags = normalizeMatchTags(vo.getMatchTags(), vo.getTour());
        String reason = normalizeRecommendReason(vo.getReasonText(), matchTags);
        item.put("recommendReason", reason);
        item.put("matchTags", matchTags);
        if (vo.getReasonTone() != null && !vo.getReasonTone().isBlank()) {
            item.put("reasonTone", vo.getReasonTone().trim());
        }
        return item;
    }

    /**
     * 规范化推荐理由文本：清洗 AI/算法腔营销词，并严格裁剪在 {@value #MAX_RECOMMEND_REASON_LENGTH} 字以内。
     *
     * @param rawReason 后端推荐引擎返回的原始 {@code reasonText}
     * @param matchTags 已归一化的匹配标签列表（用于原始理由缺失时的自然兜底）
     * @return 自然、克制且不超过 18 字的单句推荐理由
     */
    public static String normalizeRecommendReason(String rawReason, List<String> matchTags) {
        String cleaned = rawReason != null ? AI_BUZZWORD_PATTERN.matcher(rawReason).replaceAll("").trim() : "";
        // 剥离清洗后残留的首尾标点
        cleaned = cleaned.replaceAll("^[，,。；;：:·\\-\\s]+|[，,。；;：:·\\-\\s]+$", "");
        if (cleaned.isEmpty()) {
            if (matchTags != null && !matchTags.isEmpty()) {
                cleaned = "契合" + matchTags.get(0) + "偏好";
            } else {
                cleaned = "当季适游精选";
            }
        }
        if (cleaned.length() <= MAX_RECOMMEND_REASON_LENGTH) {
            return cleaned;
        }
        // 超过 18 字时优先在自然停顿标点处截断，否则硬裁到 18 字以内并去除尾部残余标点
        String clipped = cleaned.substring(0, MAX_RECOMMEND_REASON_LENGTH);
        int lastSep = Math.max(Math.max(clipped.lastIndexOf('，'), clipped.lastIndexOf('、')), clipped.lastIndexOf('·'));
        if (lastSep >= 8) {
            clipped = clipped.substring(0, lastSep);
        }
        return clipped.replaceAll("[，,。；;：:·\\-\\s]+$", "");
    }

    /**
     * 归一化单条线路的匹配标签列表（去空、去重、最多保留 {@value #MAX_MATCH_TAGS} 个）。
     */
    private List<String> normalizeMatchTags(List<String> rawMatchTags, Tour tour) {
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        if (rawMatchTags != null) {
            for (String tag : rawMatchTags) {
                String trimmed = trimToNull(tag);
                if (trimmed != null) {
                    unique.add(trimmed);
                    if (unique.size() >= MAX_MATCH_TAGS) {
                        return new ArrayList<>(unique);
                    }
                }
            }
        }
        if (unique.isEmpty() && tour != null && tour.getTags() != null) {
            for (Tag tag : tour.getTags()) {
                if (tag != null && tag.getName() != null && !tag.getName().isBlank()) {
                    unique.add(tag.getName().trim());
                    if (unique.size() >= MAX_MATCH_TAGS) {
                        break;
                    }
                }
            }
        }
        return new ArrayList<>(unique);
    }

    private List<String> parseThemeTokens(String theme) {
        if (theme == null || theme.isBlank()) {
            return Collections.emptyList();
        }
        String[] parts = theme.split("[、,，/\\s]+");
        List<String> tokens = new ArrayList<>();
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !tokens.contains(trimmed)) {
                tokens.add(trimmed);
            }
        }
        return tokens;
    }

    private String mapBudgetLevel(BigDecimal maxPrice) {
        if (maxPrice == null || maxPrice.compareTo(BigDecimal.ZERO) <= 0) {
            return "all";
        }
        if (maxPrice.compareTo(BUDGET_LEVEL_LOW_THRESHOLD) < 0) {
            return "budget";
        }
        if (maxPrice.compareTo(BUDGET_LEVEL_MID_THRESHOLD) <= 0) {
            return "comfort";
        }
        return "luxury";
    }

    private String mapDaysRange(Integer minDays, Integer maxDays) {
        int refDays;
        if (minDays != null && maxDays != null) {
            refDays = (minDays + maxDays) / 2;
        } else if (maxDays != null) {
            refDays = maxDays;
        } else if (minDays != null) {
            refDays = minDays;
        } else {
            return "all";
        }
        if (refDays <= 3) {
            return "short";
        }
        if (refDays <= 6) {
            return "medium";
        }
        return "long";
    }

    private boolean matchesHardFilters(Tour tour, String dest, BigDecimal maxPrice, Integer minDays, Integer maxDays) {
        if (dest != null) {
            boolean destMatched = (tour.getDestinationName() != null
                    && (tour.getDestinationName().contains(dest) || dest.contains(tour.getDestinationName())))
                    || (tour.getTitle() != null && tour.getTitle().contains(dest));
            if (!destMatched) {
                return false;
            }
        }
        if (maxPrice != null && tour.getPrice() != null && tour.getPrice().compareTo(maxPrice) > 0) {
            return false;
        }
        if (minDays != null && tour.getDurationDays() != null && tour.getDurationDays() < minDays) {
            return false;
        }
        if (maxDays != null && tour.getDurationDays() != null && tour.getDurationDays() > maxDays) {
            return false;
        }
        return true;
    }

    private RecommendedTourVO wrapFallbackRecommendation(Tour tour, String reason, List<String> hintTags) {
        List<String> tags = new ArrayList<>();
        if (hintTags != null && !hintTags.isEmpty()) {
            tags.addAll(hintTags.stream().limit(MAX_MATCH_TAGS).toList());
        } else if (tour.getTags() != null) {
            for (Tag t : tour.getTags()) {
                if (t != null && t.getName() != null && !t.getName().isBlank()) {
                    tags.add(t.getName().trim());
                    if (tags.size() >= MAX_MATCH_TAGS) {
                        break;
                    }
                }
            }
        }
        return RecommendedTourVO.builder()
                .tour(tour)
                .strategy("cold_start")
                .reasonText(normalizeRecommendReason(reason, tags))
                .reasonTone("brand")
                .matchTags(tags)
                .build();
    }

    private String buildPersonalizedCardTitle(String dest, String theme, boolean isPersonalized) {
        if (dest != null && theme != null) {
            return dest + " · " + theme + "精选线路";
        }
        if (dest != null) {
            return dest + "精选推荐线路";
        }
        if (theme != null) {
            return theme + "主题推荐线路";
        }
        return isPersonalized ? "结合您偏好的精选线路" : "当季精选在售线路";
    }

    private String formatPersonalizedRecommendationSummary(
            List<RecommendedTourVO> items,
            boolean isPersonalized,
            String strategy,
            UserProfileSummaryVO profileSummary,
            String dest,
            BigDecimal maxPrice,
            Integer minDays,
            Integer maxDays,
            String theme,
            boolean authenticated
    ) {
        StringBuilder sb = new StringBuilder();
        // 严格依据后端真实策略说明推荐来源，杜绝冷启动/匿名态冒充个性化画像或虚构历史记录
        if (isPersonalized) {
            sb.append("已结合");
            List<String> basis = new ArrayList<>();
            if (profileSummary != null && profileSummary.isHasExplicitPreferences()) {
                basis.add("您设置的旅行偏好");
            }
            if (profileSummary != null && profileSummary.getBehaviorCount() > 0) {
                basis.add("您的近期浏览与收藏记录");
            }
            if (basis.isEmpty()) {
                basis.add("本次指定的出行偏好");
            }
            sb.append(String.join("与", basis)).append("，为您挑选了 **").append(items.size()).append(" 条在售线路**");
        } else {
            sb.append("当前");
            if (!authenticated) {
                sb.append("为未登录状态，");
            } else {
                sb.append("尚未积累足够的偏好或浏览记录，");
            }
            sb.append("已按当季时令");
            if (dest != null || maxPrice != null || minDays != null || maxDays != null || theme != null) {
                sb.append("与您指定的筛选条件");
            }
            sb.append("为您筛选出 **").append(items.size()).append(" 条在售线路**");
        }
        sb.append("（策略：").append(strategy).append("）：\n\n");

        for (int i = 0; i < items.size(); i++) {
            RecommendedTourVO vo = items.get(i);
            Tour t = vo.getTour();
            List<String> tags = normalizeMatchTags(vo.getMatchTags(), t);
            String reason = normalizeRecommendReason(vo.getReasonText(), tags);
            sb.append(i + 1).append(". **[ID=").append(t.getId()).append("] 《").append(t.getTitle()).append("》**");
            if (t.getDestinationName() != null && !t.getDestinationName().isBlank()) {
                sb.append("（").append(t.getDestinationName()).append("）");
            }
            sb.append(" · ¥").append(t.getPrice() != null ? t.getPrice().stripTrailingZeros().toPlainString() : "-")
                    .append(" · ").append(nullToDash(t.getDuration()))
                    .append(" · 推荐依据：").append(reason);
            if (!tags.isEmpty()) {
                sb.append("（标签：").append(String.join("、", tags)).append("）");
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    /**
     * 为 {@link #exploreSimilarTours} 定位基准在售线路：优先精确匹配 {@code tourId}，
     * 否则依次按目的地、线路标题子串与关键词检索定位最相关的基准线路。
     */
    private Tour resolveBaseTourForSimilarity(Long tourId, String destOrKeyword) {
        if (tourId != null && tourId > 0) {
            Tour direct = tourMapper != null ? tourMapper.selectById(tourId) : null;
            if (direct != null) {
                return direct;
            }
            return tourService.getById(tourId);
        }
        if (destOrKeyword != null) {
            // 1. 优先按在售线路标题直接匹配（支持用户直接提及具体线路名）
            List<Tour> active = safeList(tourService.getAllActive());
            for (Tour t : active) {
                if (t != null && t.getTitle() != null
                        && (t.getTitle().contains(destOrKeyword) || destOrKeyword.contains(t.getTitle()))) {
                    return t;
                }
            }
            // 2. 按目的地匹配最优基准线路
            Destination dest = findDestinationByName(destOrKeyword);
            if (dest != null) {
                Tour byDest = findBestMatchingTour(dest, dest.getName(), null);
                if (byDest != null) {
                    return byDest;
                }
            }
            // 3. 按关键词检索在售线路
            List<Tour> found = queryMatchingTours(destOrKeyword, null, null, null, null);
            if (!found.isEmpty()) {
                return found.get(0);
            }
        }
        return null;
    }

    private String formatSimilarRecommendationSummary(Tour baseTour, List<RecommendedTourVO> similarItems) {
        StringBuilder sb = new StringBuilder();
        sb.append("参考《").append(baseTour.getTitle()).append("》的玩法、时长与价位特征，为您找到 **")
                .append(similarItems.size()).append(" 条相近的替代线路**：\n\n");
        for (int i = 0; i < similarItems.size(); i++) {
            RecommendedTourVO vo = similarItems.get(i);
            Tour t = vo.getTour();
            List<String> tags = normalizeMatchTags(vo.getMatchTags(), t);
            String reason = normalizeRecommendReason(vo.getReasonText(), tags);
            sb.append(i + 1).append(". **[ID=").append(t.getId()).append("] 《").append(t.getTitle()).append("》**");
            if (t.getDestinationName() != null && !t.getDestinationName().isBlank()) {
                sb.append("（").append(t.getDestinationName()).append("）");
            }
            sb.append(" · ¥").append(t.getPrice() != null ? t.getPrice().stripTrailingZeros().toPlainString() : "-")
                    .append(" · ").append(nullToDash(t.getDuration()))
                    .append(" · 相似依据：").append(reason);
            if (!tags.isEmpty()) {
                sb.append("（标签：").append(String.join("、", tags)).append("）");
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    private Map<String, Object> toOrderSummaryMap(Order o) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", o.getId());
        map.put("orderNo", o.getOrderNo());
        map.put("tourId", o.getTourId());
        map.put("tourTitle", o.getTourTitle());
        map.put("tourImage", o.getTourImage());
        map.put("departureDate", o.getDepartureDate() != null ? o.getDepartureDate().toString() : null);
        map.put("duration", o.getDuration());
        map.put("adultCount", o.getAdultCount());
        map.put("childCount", o.getChildCount());
        map.put("totalAmount", o.getTotalAmount());
        map.put("status", o.getStatus());
        map.put("statusText", orderStatusText(o.getStatus()));
        map.put("createTime", o.getCreateTime() != null ? o.getCreateTime().toString() : null);
        return map;
    }

    private Map<String, Object> toInquirySummaryMap(InquiryCreateResponse inq) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", inq.getId());
        map.put("inquiryNo", inq.getInquiryNo());
        map.put("type", inq.getType());
        map.put("destination", inq.getDestination());
        map.put("travelDate", inq.getTravelDate() != null ? inq.getTravelDate().toString() : null);
        map.put("peopleCount", inq.getPeopleCount());
        map.put("budget", inq.getBudget());
        map.put("content", inq.getContent());
        map.put("status", inq.getStatus());
        map.put("createTime", inq.getCreateTime() != null ? inq.getCreateTime().toString() : null);
        return map;
    }

    private Long findDestinationIdByName(String name) {
        List<Destination> destinations = safeList(destinationService.getAllActive());
        for (Destination d : destinations) {
            if (d.getName() != null && (d.getName().equalsIgnoreCase(name)
                    || d.getName().contains(name)
                    || name.contains(d.getName()))) {
                return d.getId();
            }
        }
        return null;
    }

    private Long findTourTagIdByKeyword(String keyword) {
        List<Tag> tags = safeList(tagService.getAllTags());
        for (Tag tag : tags) {
            if (tag.getName() != null && (keyword.contains(tag.getName()) || tag.getName().contains(keyword))) {
                return tag.getId();
            }
        }
        return null;
    }

    private String formatToursSummary(List<Tour> tours) {
        StringBuilder sb = new StringBuilder();
        sb.append("检索到 ").append(tours.size()).append(" 条真实在售线路：\n");
        for (int i = 0; i < Math.min(tours.size(), 6); i++) {
            Tour t = tours.get(i);
            sb.append(i + 1).append(". [ID=").append(t.getId()).append("] 《").append(t.getTitle()).append("》");
            if (t.getDestinationName() != null) {
                sb.append(" | 目的地：").append(t.getDestinationName());
            }
            sb.append(" | 售价：¥").append(t.getPrice())
                    .append(" | 时长：").append(nullToDash(t.getDuration()))
                    .append(" | 评分：").append(t.getRating() != null ? t.getRating() : "5.0")
                    .append(" | 已订：").append(t.getBookingCount() != null ? t.getBookingCount() : 0)
                    .append("\n");
        }
        return sb.toString();
    }

    private String buildSearchCardTitle(String destinationName, String q, BigDecimal maxPrice) {
        if (destinationName != null && !destinationName.isBlank()) {
            return destinationName + "精选在售线路";
        }
        if (q != null && !q.isBlank()) {
            return "“" + q + "”相关在售线路";
        }
        if (maxPrice != null) {
            return "预算 ¥" + maxPrice.stripTrailingZeros().toPlainString() + " 以内精选线路";
        }
        return "精选在售旅游线路";
    }

    private LocalDate resolveDepartureDate(String rawDate) {
        String trimmed = trimToNull(rawDate);
        if (trimmed != null) {
            try {
                LocalDate parsed = LocalDate.parse(trimmed);
                if (!parsed.isBefore(LocalDate.now())) {
                    return parsed;
                }
            } catch (DateTimeParseException ignored) {
                // 回退默认日期
            }
        }
        return LocalDate.now().plusDays(7);
    }

    private String normalizeOptionalDate(String rawDate) {
        String trimmed = trimToNull(rawDate);
        if (trimmed == null) {
            return null;
        }
        try {
            return LocalDate.parse(trimmed).toString();
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private String normalizeInquiryType(String rawType, boolean hasTour) {
        String trimmed = trimToNull(rawType);
        if (trimmed != null && ALLOWED_INQUIRY_TYPES.contains(trimmed.toLowerCase())) {
            return trimmed.toLowerCase();
        }
        return hasTour ? "product" : "custom";
    }

    private String buildDefaultInquiryContent(String destination, Tour tour, int peopleCount, String budget) {
        StringBuilder sb = new StringBuilder("希望咨询");
        if (tour != null) {
            sb.append("《").append(tour.getTitle()).append("》线路详情与排期");
        } else if (destination != null && !destination.isBlank()) {
            sb.append(destination).append("定制行程方案");
        } else {
            sb.append("专属定制旅行方案");
        }
        sb.append("，预计出行 ").append(peopleCount).append(" 人");
        if (budget != null && !budget.isBlank()) {
            sb.append("，预算约 ").append(budget.trim());
        }
        sb.append("，请联系我进一步沟通。");
        return sb.toString();
    }

    /**
     * 安全格式化行程餐饮字段，严防数据库原始 JSON 或英文键名泄露至前端与对话正文。
     *
     * <ul>
     *   <li>解析 {@code {"breakfast":...,"lunch":...,"dinner":...}} 对象为自然中文描述；</li>
     *   <li>兼容 JSON 字符串数组、普通中文文本与空值；</li>
     *   <li>遇到无法解析的损坏 JSON 时返回空串，绝不将原始花括号或英文键名透传给用户。</li>
     * </ul>
     *
     * @param rawMeals 数据库 {@code itinerary.meals} 原始字段值
     * @return 自然流畅的中文餐饮说明；无有效内容时返回空串
     */
    public String formatMealsText(String rawMeals) {
        String trimmed = trimToNull(rawMeals);
        if (trimmed == null) {
            return "";
        }
        if (looksLikeJson(trimmed)) {
            try {
                JsonNode root = JSON.readTree(trimmed);
                if (root == null || root.isNull()) {
                    return "";
                }
                if (root.isObject()) {
                    JsonNode breakfastNode = findFieldIgnoreCase(root, "breakfast");
                    JsonNode lunchNode = findFieldIgnoreCase(root, "lunch");
                    JsonNode dinnerNode = findFieldIgnoreCase(root, "dinner");
                    if (breakfastNode != null || lunchNode != null || dinnerNode != null) {
                        return formatMealNodes(breakfastNode, lunchNode, dinnerNode);
                    }
                    List<String> values = extractReadableStrings(root);
                    return String.join("，", values);
                }
                if (root.isArray()) {
                    List<String> values = extractReadableStrings(root);
                    return values.isEmpty() ? "" : ("含" + String.join("、", values));
                }
                if (root.isTextual()) {
                    return root.asText().trim();
                }
                return "";
            } catch (Exception ex) {
                log.debug("Failed to parse meals JSON: {}", trimmed, ex);
                return "";
            }
        }
        return trimmed;
    }

    private String formatMealNodes(JsonNode breakfastNode, JsonNode lunchNode, JsonNode dinnerNode) {
        String breakfastDesc = extractCustomMealDescription(breakfastNode);
        String lunchDesc = extractCustomMealDescription(lunchNode);
        String dinnerDesc = extractCustomMealDescription(dinnerNode);

        boolean hasCustomDesc = !breakfastDesc.isEmpty() || !lunchDesc.isEmpty() || !dinnerDesc.isEmpty();
        if (hasCustomDesc) {
            List<String> parts = new ArrayList<>();
            appendMealDetail(parts, "早餐", breakfastNode, breakfastDesc);
            appendMealDetail(parts, "午餐", lunchNode, lunchDesc);
            appendMealDetail(parts, "晚餐", dinnerNode, dinnerDesc);
            return String.join("，", parts);
        }

        boolean hasBreakfast = parseMealIncluded(breakfastNode);
        boolean hasLunch = parseMealIncluded(lunchNode);
        boolean hasDinner = parseMealIncluded(dinnerNode);

        if (hasBreakfast && hasLunch && hasDinner) {
            return "含早、午、晚餐";
        }
        if (hasBreakfast && hasLunch) {
            return "含早餐、午餐，晚餐可自由品尝当地美食";
        }
        if (hasBreakfast && hasDinner) {
            return "含早餐、晚餐，午餐自理";
        }
        if (hasLunch && hasDinner) {
            return "含午餐、晚餐，早餐自理";
        }
        if (hasBreakfast) {
            return "含早餐，午晚餐自理，晚上可自由觅食";
        }
        if (hasLunch) {
            return "含午餐，早晚餐自理，晚上可自由品尝当地美食";
        }
        if (hasDinner) {
            return "含晚餐，早午餐自理";
        }
        return "餐饮自理，晚上自由觅食";
    }

    private void appendMealDetail(List<String> parts, String label, JsonNode node, String customDesc) {
        if (!customDesc.isEmpty()) {
            parts.add(label + "：" + customDesc);
        } else if (parseMealIncluded(node)) {
            parts.add("含" + label);
        } else if (node != null && !node.isNull()) {
            parts.add(label + "自理");
        }
    }

    private String extractCustomMealDescription(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return "";
        }
        String text = node.asText().trim();
        if (text.isEmpty()) {
            return "";
        }
        String lower = text.toLowerCase();
        if (Set.of("true", "false", "1", "0", "yes", "no", "y", "n", "是", "否", "含", "不含", "包含", "无", "自理")
                .contains(lower)) {
            return "";
        }
        return text;
    }

    private boolean parseMealIncluded(JsonNode node) {
        if (node == null || node.isNull()) {
            return false;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        if (node.isNumber()) {
            return node.asInt() != 0;
        }
        if (node.isTextual()) {
            String lower = node.asText().trim().toLowerCase();
            return Set.of("true", "1", "yes", "y", "是", "含", "包含").contains(lower);
        }
        return false;
    }

    private JsonNode findFieldIgnoreCase(JsonNode obj, String fieldName) {
        if (obj == null || !obj.isObject()) {
            return null;
        }
        JsonNode direct = obj.get(fieldName);
        if (direct != null) {
            return direct;
        }
        for (Map.Entry<String, JsonNode> entry : obj.properties()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(fieldName)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private List<String> parseStringArray(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return Collections.emptyList();
        }
        if (looksLikeJson(trimmed)) {
            try {
                JsonNode root = JSON.readTree(trimmed);
                return extractReadableStrings(root);
            } catch (Exception ex) {
                log.debug("Failed to parse JSON array/object field: {}", trimmed, ex);
                return Collections.emptyList();
            }
        }
        String[] parts = trimmed.split("[、,，;；\\r\\n]+");
        List<String> result = new ArrayList<>();
        for (String p : parts) {
            String item = p.trim();
            if (!item.isEmpty()) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * 清洗可能包含 JSON 数组/对象的文本列（如 {@code highlights / includes / excludes / tips}），
     * 统一转换为可读中文短语，彻底杜绝原始 JSON 语法字符泄露。
     */
    private String formatPlainOrJsonText(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return "";
        }
        if (!looksLikeJson(trimmed)) {
            return trimmed;
        }
        try {
            JsonNode root = JSON.readTree(trimmed);
            if (root == null || root.isNull()) {
                return "";
            }
            if (root.isObject() && (findFieldIgnoreCase(root, "breakfast") != null
                    || findFieldIgnoreCase(root, "lunch") != null
                    || findFieldIgnoreCase(root, "dinner") != null)) {
                return formatMealsText(trimmed);
            }
            List<String> items = extractReadableStrings(root);
            return String.join(root.isArray() ? "、" : "，", items);
        } catch (Exception ex) {
            log.debug("Failed to parse JSON text field: {}", trimmed, ex);
            return "";
        }
    }

    private List<String> extractReadableStrings(JsonNode node) {
        if (node == null || node.isNull()) {
            return Collections.emptyList();
        }
        List<String> items = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode child : node) {
                items.addAll(extractReadableStrings(child));
            }
        } else if (node.isObject()) {
            for (String preferredKey : List.of("name", "title", "label", "text", "content", "value", "desc")) {
                JsonNode preferred = findFieldIgnoreCase(node, preferredKey);
                if (preferred != null && preferred.isValueNode() && !preferred.isNull()) {
                    String val = preferred.asText().trim();
                    if (!val.isEmpty()) {
                        items.add(val);
                        return items;
                    }
                }
            }
            for (Map.Entry<String, JsonNode> entry : node.properties()) {
                JsonNode valNode = entry.getValue();
                if (valNode != null && valNode.isTextual()) {
                    String val = valNode.asText().trim();
                    if (!val.isEmpty()) {
                        items.add(val);
                    }
                } else if (valNode != null && valNode.isContainerNode()) {
                    items.addAll(extractReadableStrings(valNode));
                }
            }
        } else if (node.isValueNode()) {
            String val = node.asText().trim();
            if (!val.isEmpty()) {
                items.add(val);
            }
        }
        return items;
    }

    private boolean looksLikeJson(String text) {
        return (text.startsWith("{") && text.endsWith("}"))
                || (text.startsWith("[") && text.endsWith("]"));
    }

    private String orderStatusText(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "待付款";
            case 1 -> "已付款";
            case 2 -> "已确认";
            case 3 -> "已完成";
            case 4 -> "已取消";
            case 5 -> "已退款";
            default -> "状态(" + status + ")";
        };
    }

    private List<Destination> loadActiveDestinations() {
        if (destinationMapper != null) {
            List<Destination> fromMapper = destinationMapper.selectAllActive();
            if (fromMapper != null && !fromMapper.isEmpty()) {
                return fromMapper;
            }
        }
        return safeList(destinationService.getAllActive());
    }

    private Destination findDestinationByName(String name) {
        String trimmed = trimToNull(name);
        if (trimmed == null) {
            return null;
        }
        List<Destination> destinations = loadActiveDestinations();
        for (Destination d : destinations) {
            if (d.getName() != null && (d.getName().equalsIgnoreCase(trimmed)
                    || d.getName().contains(trimmed)
                    || trimmed.contains(d.getName()))) {
                return d;
            }
        }
        return null;
    }

    private Tour findBestMatchingTour(Destination dest, String destName, Integer requestedDays) {
        List<Tour> candidates = new ArrayList<>();
        if (dest != null && dest.getId() != null) {
            List<Tour> byDest = tourMapper.selectByDestinationId(dest.getId());
            if (byDest != null) {
                candidates.addAll(byDest);
            }
        }
        if (candidates.isEmpty() && destName != null && !destName.isBlank()) {
            List<Tour> bySearch = tourMapper.search(destName);
            if (bySearch != null) {
                candidates.addAll(bySearch);
            }
        }
        if (candidates.isEmpty()) {
            candidates.addAll(queryMatchingTours(null, destName, null, null, null));
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.stream()
                .filter(t -> t != null && (t.getStatus() == null || Integer.valueOf(1).equals(t.getStatus())))
                .min(Comparator.comparingInt(t -> {
                    if (requestedDays != null && t.getDurationDays() != null) {
                        return Math.abs(t.getDurationDays() - requestedDays);
                    }
                    return 0;
                }))
                .orElse(candidates.get(0));
    }

    private List<Itinerary> loadTourItineraries(Tour tour) {
        if (tour == null) {
            return Collections.emptyList();
        }
        if (itineraryMapper != null && tour.getId() != null) {
            List<Itinerary> list = itineraryMapper.selectByTourId(tour.getId());
            if (list != null && !list.isEmpty()) {
                return list;
            }
        }
        if (tour.getId() != null) {
            List<Itinerary> fromTourMapper = tourMapper.selectTourItinerary(tour.getId());
            if (fromTourMapper != null && !fromTourMapper.isEmpty()) {
                return fromTourMapper;
            }
        }
        if (tour.getItineraries() != null && !tour.getItineraries().isEmpty()) {
            return tour.getItineraries();
        }
        if (tour.getId() != null) {
            Tour detail = tourService.getById(tour.getId());
            if (detail != null && detail.getItineraries() != null) {
                return detail.getItineraries();
            }
        }
        return Collections.emptyList();
    }

    private int resolveItineraryDays(Integer requestedDays, Tour matchedTour, Destination matchedDest) {
        if (requestedDays != null && requestedDays > 0) {
            return Math.min(requestedDays, 14);
        }
        if (matchedTour != null && matchedTour.getDurationDays() != null && matchedTour.getDurationDays() >= 1) {
            return Math.min(matchedTour.getDurationDays(), 14);
        }
        if (matchedDest != null && matchedDest.getDuration() != null) {
            Matcher m = DURATION_DAYS_PATTERN.matcher(matchedDest.getDuration());
            if (m.find()) {
                try {
                    int parsed = Integer.parseInt(m.group(1));
                    if (parsed >= 1 && parsed <= 14) {
                        return parsed;
                    }
                } catch (NumberFormatException ignored) {
                    // fallback below
                }
            }
        }
        return 5;
    }

    private int resolveItineraryBudget(BigDecimal requestedBudget, Tour matchedTour, Destination matchedDest,
                                       int days, int travelers) {
        if (requestedBudget != null && requestedBudget.compareTo(BigDecimal.ZERO) > 0) {
            return requestedBudget.setScale(0, RoundingMode.HALF_UP).intValue();
        }
        if (matchedTour != null && matchedTour.getPrice() != null && matchedTour.getPrice().compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal basePerPerson = matchedTour.getPrice();
            if (matchedTour.getDurationDays() != null && matchedTour.getDurationDays() > 0 && matchedTour.getDurationDays() != days) {
                basePerPerson = basePerPerson
                        .multiply(BigDecimal.valueOf(days))
                        .divide(BigDecimal.valueOf(matchedTour.getDurationDays()), 0, RoundingMode.HALF_UP);
            }
            return basePerPerson.multiply(BigDecimal.valueOf(travelers)).setScale(0, RoundingMode.HALF_UP).intValue();
        }
        if (matchedDest != null && matchedDest.getPrice() != null && matchedDest.getPrice().compareTo(BigDecimal.ZERO) > 0) {
            return matchedDest.getPrice().multiply(BigDecimal.valueOf(travelers)).setScale(0, RoundingMode.HALF_UP).intValue();
        }
        return days * 700 * travelers;
    }

    private List<Map<String, Object>> buildBudgetBreakdown(int totalBudget, String destName, int days,
                                                           int travelers, Tour matchedTour) {
        int transport = Math.round(totalBudget * 0.30f);
        int hotel = Math.round(totalBudget * 0.30f);
        int tickets = Math.round(totalBudget * 0.18f);
        int food = Math.round(totalBudget * 0.14f);
        int contingency = Math.max(0, totalBudget - transport - hotel - tickets - food);

        String tourRef = matchedTour != null ? ("参考在售线路《" + matchedTour.getTitle() + "》定价") : (destName + "常规出行标准");

        List<Map<String, Object>> breakdown = new ArrayList<>();
        breakdown.add(budgetRow("交通往返", transport, travelers + "人往返大交通及" + destName + "当地接驳用车"));
        breakdown.add(budgetRow("品质住宿", hotel, Math.max(1, days - 1) + "晚精选酒店/特色民宿（" + tourRef + "）"));
        breakdown.add(budgetRow("门票与体验", tickets, "核心景区首道门票、观光车及特色体验项目"));
        breakdown.add(budgetRow("当地美食", food, days + "天正餐与当地特色风味小吃"));
        breakdown.add(budgetRow("应急与杂费", contingency, "保险、伴手礼及行程弹性备用金"));
        return breakdown;
    }

    private Map<String, Object> budgetRow(String label, int amount, String note) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("label", label);
        row.put("amount", amount);
        row.put("note", note);
        return row;
    }

    private List<Map<String, Object>> buildDailyPlan(String destName, int days, String preference,
                                                     Destination dest, Tour tour, List<Itinerary> realItineraries) {
        Map<Integer, Itinerary> byDay = new LinkedHashMap<>();
        for (int i = 0; i < realItineraries.size(); i++) {
            Itinerary it = realItineraries.get(i);
            int dayNum = (it.getDayNumber() != null && it.getDayNumber() > 0) ? it.getDayNumber() : (i + 1);
            byDay.putIfAbsent(dayNum, it);
        }

        List<String> highlights = new ArrayList<>();
        if (tour != null) {
            highlights.addAll(parseStringArray(tour.getHighlights()));
        }
        if (highlights.isEmpty() && dest != null) {
            highlights.addAll(parseStringArray(dest.getHighlights()));
        }
        String destTips = dest != null ? formatPlainOrJsonText(dest.getTips()) : "";
        String defaultTip = !destTips.isEmpty()
                ? truncate(destTips, 60)
                : "建议提前预约热门景区门票，合理安排休息时间。";
        String prefNote = (preference != null && !preference.isBlank()) ? ("，融入" + preference + "体验") : "";

        List<Map<String, Object>> plan = new ArrayList<>();
        for (int d = 1; d <= days; d++) {
            Itinerary real = byDay.get(d);
            Map<String, Object> dayMap = new LinkedHashMap<>();
            dayMap.put("day", d);

            if (real != null) {
                List<String> spots = parseStringArray(real.getScenicSpots());
                List<String> acts = parseStringArray(real.getActivities());
                String content = firstNonBlank(formatPlainOrJsonText(real.getContent()), destName + "精华游览");
                String titleText = formatPlainOrJsonText(real.getTitle());
                String mealsText = formatMealsText(real.getMeals());
                String stayText = formatPlainOrJsonText(real.getAccommodation());
                String tipText = formatPlainOrJsonText(real.getTips());

                dayMap.put("title", firstNonBlank(titleText, "第" + d + "天：" + destName + "深度游览"));
                dayMap.put("morning", !spots.isEmpty()
                        ? ("前往 " + spots.get(0) + " 游览，" + truncate(content, 55))
                        : ("上午安排：" + truncate(content, 70)));
                dayMap.put("afternoon", spots.size() > 1
                        ? ("打卡 " + String.join("、", spots.subList(1, Math.min(spots.size(), 3))) + prefNote)
                        : (!acts.isEmpty() ? ("体验 " + String.join("、", acts) + prefNote) : ("深度漫游" + destName + "周边人文与自然风光" + prefNote)));
                dayMap.put("evening", firstNonBlank(mealsText, "品尝" + destName + "当地特色晚餐，自由休闲夜游"));
                dayMap.put("stay", firstNonBlank(stayText, d == days ? "返程温馨的家" : (destName + "精选品质酒店")));
                dayMap.put("tip", firstNonBlank(tipText, defaultTip));
            } else {
                String spot = !highlights.isEmpty()
                        ? highlights.get((d - 1) % highlights.size())
                        : (destName + "核心风景区");
                if (d == 1) {
                    dayMap.put("title", "抵达" + destName + " · 轻松适应与初印象");
                    dayMap.put("morning", "搭乘航班/高铁抵达" + destName + "，专车接站前往酒店办理入住");
                    dayMap.put("afternoon", "休整适应气候，前往" + spot + "周边轻松漫步" + prefNote);
                    dayMap.put("evening", "打卡当地口碑老字号，品尝" + destName + "地道风味晚餐");
                    dayMap.put("stay", destName + "精选舒适酒店");
                    dayMap.put("tip", "首日避免过度疲劳，注意补水与当地温差变化。");
                } else if (d == days) {
                    dayMap.put("title", destName + "悠闲收官 · 满载返程");
                    dayMap.put("morning", "睡到自然醒，逛当地特色集市挑选伴手礼，或在" + spot + "补拍美照");
                    dayMap.put("afternoon", "整理行李退房，根据返程交通时间专车送站/送机");
                    dayMap.put("evening", "顺利返回温馨的家，结束愉快的" + destName + "之旅");
                    dayMap.put("stay", "返程温馨的家");
                    dayMap.put("tip", "请至少提前 2 小时抵达机场/车站，核对证件与随身行李。");
                } else {
                    dayMap.put("title", destName + "精华探索 · " + spot);
                    dayMap.put("morning", "早餐后出发，深度游览核心亮点【" + spot + "】，避开午间人流高峰");
                    dayMap.put("afternoon", "继续探索" + destName + "沿线秘境与观景台" + prefNote);
                    dayMap.put("evening", "品尝特色美食，体验当地夜色与慢生活节奏");
                    dayMap.put("stay", destName + "核心区精选酒店/特色民宿");
                    dayMap.put("tip", defaultTip);
                }
            }
            plan.add(dayMap);
        }
        return plan;
    }

    private String resolveSeason(String rawSeason, Destination dest) {
        String trimmed = trimToNull(rawSeason);
        if (trimmed != null) {
            if (trimmed.contains("春")) return "春季";
            if (trimmed.contains("夏")) return "夏季";
            if (trimmed.contains("秋")) return "秋季";
            if (trimmed.contains("冬")) return "冬季";
            return trimmed;
        }
        int month = LocalDate.now().getMonthValue();
        if (month >= 3 && month <= 5) return "春季";
        if (month >= 6 && month <= 8) return "夏季";
        if (month >= 9 && month <= 11) return "秋季";
        return "冬季";
    }

    private String detectClimateProfile(String destName) {
        if (destName == null) {
            return "general";
        }
        if (containsAnyKeyword(destName, "西藏", "拉萨", "林芝", "川西", "稻城", "亚丁", "色达", "香格里拉", "青海", "甘南", "高原")) {
            return "plateau";
        }
        if (containsAnyKeyword(destName, "三亚", "海口", "万宁", "海岛", "厦门", "北海", "普吉", "巴厘", "马尔代夫")) {
            return "island";
        }
        if (containsAnyKeyword(destName, "新疆", "喀纳斯", "伊犁", "敦煌", "北疆", "南疆", "呼伦贝尔", "漠河")) {
            return "northwest";
        }
        if (containsAnyKeyword(destName, "张家界", "九寨沟", "黄山", "武功山", "泰山", "丽江", "玉龙", "大理", "峨眉")) {
            return "mountain";
        }
        if (containsAnyKeyword(destName, "江南", "杭州", "苏州", "乌镇", "西塘", "桂林", "阳朔", "成都", "重庆", "西双版纳")) {
            return "watertown";
        }
        return "general";
    }

    private String climateProfileLabel(String profile) {
        return switch (profile) {
            case "plateau" -> "高原防高反与防寒防晒";
            case "island" -> "热带海岛防晒与涉水";
            case "northwest" -> "西北大温差与防风防沙";
            case "mountain" -> "山岳徒步防滑与防雨";
            case "watertown" -> "水乡多雨与轻便步行";
            default -> "通用舒适出行";
        };
    }

    private List<Map<String, Object>> buildPackingGroups(String profile, int days, String season) {
        List<Map<String, Object>> groups = new ArrayList<>();

        // 1. 证件与财务
        List<Map<String, Object>> docItems = new ArrayList<>();
        docItems.add(packingItem("doc-1", "身份证原件（及儿童户口本/出生证明）", true));
        docItems.add(packingItem("doc-2", "银行卡、少量现金与手机支付", true));
        docItems.add(packingItem("doc-3", "机票/高铁/酒店电子预订单截图备份", true));
        docItems.add(packingItem("doc-4", "驾照、学生证或优惠证件（如适用）", false));
        if ("plateau".equals(profile)) {
            docItems.add(packingItem("doc-5", "边防证（前往珠峰/阿里等边境区域必备）", false));
        }
        groups.add(packingGroup("证件与财务", docItems));

        // 2. 衣物与鞋履
        List<Map<String, Object>> clothItems = new ArrayList<>();
        int underwearSets = Math.min(days + 1, 7);
        switch (profile) {
            case "plateau" -> {
                clothItems.add(packingItem("cloth-1", "三合一防风冲锋衣或加厚抓绒外套", true));
                clothItems.add(packingItem("cloth-2", "轻薄羽绒服（应对早晚及垭口低温）", true));
                clothItems.add(packingItem("cloth-3", "保暖毛线帽、防风围巾与手套", true));
                clothItems.add(packingItem("cloth-4", "防滑防水高帮徒步鞋", true));
                clothItems.add(packingItem("cloth-5", "速干贴身内衣与换洗袜子（" + underwearSets + "套）", true));
            }
            case "island" -> {
                clothItems.add(packingItem("cloth-1", "透气速干短袖/度假裙装（" + Math.min(days, 6) + "套）", true));
                clothItems.add(packingItem("cloth-2", "泳衣、泳镜与速干沙滩浴巾", true));
                clothItems.add(packingItem("cloth-3", "UPF50+ 防晒冰袖、防晒衣与宽檐遮阳帽", true));
                clothItems.add(packingItem("cloth-4", "防滑沙滩拖鞋与涉水溯溪鞋", true));
                clothItems.add(packingItem("cloth-5", "轻薄长袖外套（机舱及室内空调房备用）", false));
            }
            case "northwest" -> {
                clothItems.add(packingItem("cloth-1", "洋葱式分层穿搭（冲锋衣 + 抓绒 + 透气内搭）", true));
                clothItems.add(packingItem("cloth-2", "耐磨防沙运动鞋或轻徒步鞋", true));
                clothItems.add(packingItem("cloth-3", "防风魔术头巾与遮阳帽（防风沙防紫外线）", true));
                clothItems.add(packingItem("cloth-4", "换洗衣物与厚棉袜（" + underwearSets + "套）", true));
            }
            case "mountain" -> {
                clothItems.add(packingItem("cloth-1", "防滑缓震登山鞋/徒步鞋", true));
                clothItems.add(packingItem("cloth-2", "轻便防风冲锋衣与速干运动裤", true));
                clothItems.add(packingItem("cloth-3", "便携一次性雨衣（山间天气多变）", true));
                clothItems.add(packingItem("cloth-4", "换洗速干衣袜（" + underwearSets + "套）", true));
                clothItems.add(packingItem("cloth-5", "折叠登山杖与护膝", false));
            }
            case "watertown" -> {
                clothItems.add(packingItem("cloth-1", "轻便透气步行鞋（古镇石板路防滑舒适）", true));
                clothItems.add(packingItem("cloth-2", "便携晴雨两用折叠伞", true));
                clothItems.add(packingItem("cloth-3", "舒适休闲换洗衣物（" + Math.min(days, 6) + "套）", true));
                clothItems.add(packingItem("cloth-4", "薄针织开衫或防风外套（临水早晚偏凉）", false));
            }
            default -> {
                clothItems.add(packingItem("cloth-1", "舒适换洗衣物（" + underwearSets + "套）", true));
                clothItems.add(packingItem("cloth-2", "轻便防滑运动鞋", true));
                clothItems.add(packingItem("cloth-3", "防风薄外套（应对室内外温差）", true));
                clothItems.add(packingItem("cloth-4", "便携折叠晴雨伞", false));
            }
        }
        if (season.contains("冬")) {
            clothItems.add(packingItem("cloth-season", "保暖内衣、厚羽绒服与暖宝宝贴", true));
        } else if (season.contains("夏") && !"island".equals(profile)) {
            clothItems.add(packingItem("cloth-season", "轻薄透气短袖与防晒冰袖", false));
        }
        groups.add(packingGroup("衣物与鞋履", clothItems));

        // 3. 防护与常备药品
        List<Map<String, Object>> careItems = new ArrayList<>();
        switch (profile) {
            case "plateau" -> {
                careItems.add(packingItem("care-1", "便携氧气瓶/指夹血氧仪与葡萄糖口服液（防高反）", true));
                careItems.add(packingItem("care-2", "高原高倍防晒霜（SPF50+）、防紫外线墨镜与润唇膏", true));
                careItems.add(packingItem("care-3", "布洛芬/感冒药、肠胃药与晕车贴", true));
                careItems.add(packingItem("care-4", "强效保湿面霜与便携保温杯（多喝热水）", false));
            }
            case "island" -> {
                careItems.add(packingItem("care-1", "防水防汗高倍防晒霜（SPF50+ PA++++）", true));
                careItems.add(packingItem("care-2", "晒后修复芦荟胶与偏光太阳镜", true));
                careItems.add(packingItem("care-3", "驱蚊防虫喷雾与肠胃常备药", true));
                careItems.add(packingItem("care-4", "晕船贴（出海浮潜/游艇备用）", false));
            }
            case "mountain" -> {
                careItems.add(packingItem("care-1", "创可贴、碘伏棉签与肌肉放松贴", true));
                careItems.add(packingItem("care-2", "防晒霜、驱蚊液与个人常备药", true));
                careItems.add(packingItem("care-3", "轻量化保温水壶与能量棒", false));
            }
            default -> {
                careItems.add(packingItem("care-1", "个人洗漱护肤品与防晒霜", true));
                careItems.add(packingItem("care-2", "肠胃药、感冒药、创可贴与驱蚊液", true));
                careItems.add(packingItem("care-3", "便携湿巾、干纸巾与免洗洗手液", false));
            }
        }
        groups.add(packingGroup("防护与药品", careItems));

        // 4. 数码与出行配件
        List<Map<String, Object>> techItems = new ArrayList<>();
        techItems.add(packingItem("tech-1", "手机、原装快充头与数据线", true));
        techItems.add(packingItem("tech-2", "大容量充电宝（≤20000mAh，符合登机标准）", true));
        if ("island".equals(profile)) {
            techItems.add(packingItem("tech-3", "手机防水密封袋（浮潜/海滩拍照必备）", true));
        } else if ("watertown".equals(profile) || "mountain".equals(profile)) {
            techItems.add(packingItem("tech-3", "防雨防水鞋套与轻便双肩日用包", false));
        }
        techItems.add(packingItem("tech-4", "相机、备用电池与高速存储卡", false));
        techItems.add(packingItem("tech-5", "U型颈枕、耳塞与便携分装收纳袋", false));
        groups.add(packingGroup("数码与配件", techItems));

        return groups;
    }

    private Map<String, Object> packingGroup(String category, List<Map<String, Object>> items) {
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("category", category);
        group.put("items", items);
        return group;
    }

    private Map<String, Object> packingItem(String id, String text, boolean essential) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", id);
        item.put("text", text);
        item.put("essential", essential);
        return item;
    }

    private boolean containsAnyKeyword(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private <T> List<T> safeList(List<T> list) {
        return list != null ? list : Collections.emptyList();
    }

    private String nullToDash(String v) {
        return (v == null || v.isBlank()) ? "-" : v;
    }

    private String truncate(String v, int maxLen) {
        if (v == null) {
            return "";
        }
        return v.length() <= maxLen ? v : v.substring(0, maxLen) + "...";
    }

    private String trimToNull(String v) {
        if (v == null) {
            return null;
        }
        String trimmed = v.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return "";
    }
}
