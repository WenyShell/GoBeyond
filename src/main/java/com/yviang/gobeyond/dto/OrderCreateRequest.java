package com.yviang.gobeyond.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 创建订单请求 DTO（仅接受白名单字段，金额与用户归属完全由服务端计算与绑定）
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class OrderCreateRequest {

    @JsonDeserialize(using = StrictNumberDeserializers.StrictLongDeserializer.class)
    private Long tourId;

    private String departureDate;

    @JsonDeserialize(using = StrictNumberDeserializers.StrictIntegerDeserializer.class)
    private Integer adultCount;

    @JsonDeserialize(using = StrictNumberDeserializers.StrictIntegerDeserializer.class)
    private Integer childCount;

    private String contactName;

    private String contactPhone;

    private String contactEmail;

    private String contactWechat;

    private String remark;
}
