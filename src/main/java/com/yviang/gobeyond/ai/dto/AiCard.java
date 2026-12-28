package com.yviang.gobeyond.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * AI 对话结构化交互卡片（与前端 {@code frontend/src/utils/aiCards.js} 及 {@code AiAssistant.vue} 契约严格对齐）。
 *
 * <p>各 {@link #type} 对应的标准载荷契约：</p>
 * <ul>
 *   <li>{@code tour_list}：使用 {@link #id}、{@link #title}、{@link #items}（每项含 {@code id/title/price/duration/rating/coverImage}，
 *       推荐场景额外附带 {@code recommendReason}（不超过 18 字）与 {@code matchTags}（最多 2 个））；</li>
 *   <li>{@code tour_compare}：使用 {@link #id}、{@link #title}、{@link #items}（2~4 条在售线路横向对比字段）；</li>
 *   <li>{@code custom_itinerary}：使用 {@link #id}、{@link #title}、{@link #payload}（含 {@code destinationName/days/travelers/totalBudget/budgetBreakdown/dailyPlan}）；</li>
 *   <li>{@code packing_checklist}：使用稳定 {@link #id}（前端用于 {@code localStorage} 持久化勾选状态）、{@link #title}、
 *       {@link #payload}（含 {@code destinationName/days/season/groups}）；</li>
 *   <li>{@code order_draft}：使用稳定 {@link #id}、{@link #title}、{@link #payload}（含 {@code tourId/tourTitle/departureDate/adultCount/childCount/adultPrice/childPrice/totalAmount/contactName/contactPhone/remark/requiresAuth}）；</li>
 *   <li>{@code inquiry_draft}：使用稳定 {@link #id}、{@link #title}、{@link #payload}（含 {@code type/destination/travelDate/peopleCount/budget/content/name/phone/email/tourId/tourTitle/source/sourceId/requiresAuth}）；</li>
 *   <li>{@code order_receipt} / {@code inquiry_receipt}：使用稳定 {@link #id}、{@link #title}、{@link #payload}（落库后的回执单号、金额、状态等）；</li>
 *   <li>{@code my_records}：使用 {@link #id}、{@link #title}、{@link #orders}、{@link #inquiries}；</li>
 *   <li>{@code auth_required}：使用 {@link #id}、{@link #title}、{@link #message}、{@link #redirect}（固定 {@code /login}）。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AiCard {

    /** 卡片稳定唯一标识（用于前端状态持久化，尤其是 {@code packing_checklist} 勾选缓存与表单草稿识别） */
    private String id;

    /** 卡片类型编码，决定前端渲染组件与交互能力 */
    private String type;

    /** 卡片顶部展示标题 */
    private String title;

    /** 列表类卡片条目集合（适用于 {@code tour_list}、{@code tour_compare}） */
    private List<Map<String, Object>> items;

    /** 结构化对象载荷（适用于 {@code custom_itinerary}、{@code packing_checklist}、草稿卡与回执卡） */
    private Map<String, Object> payload;

    /** 当前用户近期订单列表（适用于 {@code my_records}） */
    private List<Map<String, Object>> orders;

    /** 当前用户近期咨询列表（适用于 {@code my_records}） */
    private List<Map<String, Object>> inquiries;

    /** 提示文案（适用于 {@code auth_required} 等引导类卡片） */
    private String message;

    /** 站内跳转路径（适用于 {@code auth_required}，如 {@code /login}） */
    private String redirect;
}
